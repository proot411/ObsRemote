package com.wolfplayz.obsremote

import com.wolfplayz.obsremote.data.ws.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthTest {

    @Test
    fun sha256Base64_matchesKnownVector() {
        // base64(sha256("abc")) — validates the digest + base64 plumbing.
        assertEquals(
            "ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=",
            Protocol.sha256Base64("abc"),
        )
    }

    @Test
    fun authString_matchesManualComputation() {
        val password = "supersecretpassword"
        val salt = "lM1GncleQOaCu9lT1yeUZhFYnqhsLLP1G5lAGo3ixaI="
        val challenge = "+IxH4CnCiqpX1rM9scsNynZzbOe4KhDeYcTNS3PDaeY="

        val secret = Protocol.sha256Base64(password + salt)
        val expected = Protocol.sha256Base64(secret + challenge)

        assertEquals(expected, Protocol.buildAuthString(password, salt, challenge))
        // A SHA-256 digest base64-encodes to 44 characters.
        assertEquals(44, expected.length)
    }

    @Test
    fun authString_dependsOnPasswordAndChallenge() {
        val base = Protocol.buildAuthString("pw", "salt", "challenge")
        assertNotEquals(base, Protocol.buildAuthString("pw2", "salt", "challenge"))
        assertNotEquals(base, Protocol.buildAuthString("pw", "salt2", "challenge"))
        assertNotEquals(base, Protocol.buildAuthString("pw", "salt", "challenge2"))
        assertTrue(Protocol.buildAuthString("", "s", "c").isNotBlank())
    }
}
