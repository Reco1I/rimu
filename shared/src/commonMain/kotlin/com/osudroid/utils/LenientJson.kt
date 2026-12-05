package com.osudroid.utils

import kotlinx.serialization.json.Json

/**
 * Parses JSON as leniently as Android's org.json: comments, trailing commas and unquoted strings are
 * accepted.
 */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
val LenientJson = Json {
    isLenient = true
    allowComments = true
    allowTrailingComma = true
}
