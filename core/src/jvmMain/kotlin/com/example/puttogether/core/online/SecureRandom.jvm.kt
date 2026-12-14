package com.example.puttogether.core.online

import kotlin.random.Random
import kotlin.random.asKotlinRandom

internal actual fun secureRandom(): Random = java.security.SecureRandom().asKotlinRandom()
