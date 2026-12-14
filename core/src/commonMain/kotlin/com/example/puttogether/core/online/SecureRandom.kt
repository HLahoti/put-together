package com.example.puttogether.core.online

import kotlin.random.Random

/** The platform's cryptographically secure random source (SecureRandom, crypto.getRandomValues). */
internal expect fun secureRandom(): Random
