// The web worker of the game's database on the web (com/osudroid/data/OsuDatabase.web.kt): SQLite
// WASM behind the protocol of androidx's WebWorkerSQLiteDriver, which Room talks to. See that class's
// documentation for the messages: requests are { id, data: { cmd, ... } }, answered with { id, data }
// or { id, error }, but for "close", which isn't answered.
//
// ":memory:" opens a database in memory. Other names are files in the origin private file system,
// through SQLite's "opfs-sahpool" VFS, which, unlike the "opfs" one, doesn't need the page to be
// cross-origin isolated (COOP/COEP headers), which would keep it from loading the mirrors' images
// and songs. Only one tab can have the pool open at a time.

import sqlite3InitModule from '@sqlite.org/sqlite-wasm';

let sqlite3 = null;
let pool = null;

const databases = new Map();
const statements = new Map();

let nextDatabaseId = 0;
let nextStatementId = 0;

async function openFileDatabase(fileName) {
    if (pool === null) {
        pool = await sqlite3.installOpfsSAHPoolVfs({ name: 'rimu-sahpool' });
    }
    return new pool.OpfsSAHPoolDb(fileName.startsWith('/') ? fileName : '/' + fileName);
}

async function open(id, data) {
    const database = data.fileName === ':memory:' || data.fileName === ''
        ? new sqlite3.oo1.DB(':memory:', 'c')
        : await openFileDatabase(data.fileName);
    const databaseId = nextDatabaseId++;
    databases.set(databaseId, database);
    return { databaseId: databaseId };
}

function prepare(id, data) {
    const database = databases.get(data.databaseId);
    if (!database) throw new Error('Invalid database ID: ' + data.databaseId);

    const statement = database.prepare(data.sql);
    const statementId = nextStatementId++;
    statements.set(statementId, statement);

    const columnNames = [];
    for (let i = 0; i < statement.columnCount; i++) {
        columnNames.push(sqlite3.capi.sqlite3_column_name(statement, i));
    }
    return {
        statementId: statementId,
        parameterCount: sqlite3.capi.sqlite3_bind_parameter_count(statement),
        columnNames: columnNames,
    };
}

function step(id, data) {
    const statement = statements.get(data.statementId);
    if (!statement) throw new Error('Invalid statement ID: ' + data.statementId);

    statement.reset();
    statement.clearBindings();
    const bindings = data.bindings || [];
    for (let i = 0; i < bindings.length; i++) {
        statement.bind(i + 1, bindings[i]);
    }

    const rows = [];
    const columnTypes = [];
    while (statement.step()) {
        if (columnTypes.length === 0) {
            for (let i = 0; i < statement.columnCount; i++) {
                columnTypes.push(sqlite3.capi.sqlite3_column_type(statement, i));
            }
        }
        rows.push(statement.get([]));
    }
    return { rows: rows, columnTypes: columnTypes };
}

function close(data) {
    // Ids start at 0: they're compared with null, never tested for truthiness.
    if (data.statementId != null) {
        const statement = statements.get(data.statementId);
        if (statement) {
            statement.finalize();
            statements.delete(data.statementId);
        }
    }
    if (data.databaseId != null) {
        const database = databases.get(data.databaseId);
        if (database) {
            database.close();
            databases.delete(data.databaseId);
        }
    }
}

const commands = { open: open, prepare: prepare, step: step };

async function handle(message) {
    const id = message.id;
    const data = message.data;
    if (data == null || data.cmd == null) {
        postMessage({ id: id, error: "Invalid request, missing 'data' or its 'cmd'." });
        return;
    }
    if (data.cmd === 'close') {
        try { close(data); } catch (error) { console.error('rimu-sqlite-worker: close', error); }
        return;
    }
    const command = commands[data.cmd];
    if (!command) {
        postMessage({ id: id, error: "Invalid request, unknown command: '" + data.cmd + "'." });
        return;
    }
    try {
        postMessage({ id: id, data: await command(id, data) });
    } catch (error) {
        postMessage({ id: id, error: String(error && error.message || error) });
    }
}

// Requests are handled one at a time, in order, as SQLite's connections are used.
let queue = Promise.resolve();
const ready = sqlite3InitModule().then(instance => { sqlite3 = instance; });

onmessage = (event) => {
    queue = queue.then(() => ready).then(() => handle(event.data));
};
