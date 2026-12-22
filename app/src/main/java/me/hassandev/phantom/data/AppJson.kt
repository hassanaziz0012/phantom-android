package me.hassandev.phantom.data

import kotlinx.serialization.json.Json

/** JSON as the app reads it: unknown fields are fine, since the other side may be newer. */
val AppJson = Json { ignoreUnknownKeys = true }
