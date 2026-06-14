package com.expensetracker.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the PBKDF2 password helper.
 *
 * We don't pin the exact output (PBKDF2 uses a random salt every call), so
 * two hashes of the same input must DIFFER while both still verify().
 */
class PasswordUtilTest {

    @Test
    void hashIsNotPlaintextAndIsLongEnough() {
        String h = PasswordUtil.hash("hunter2!");
        assertNotEquals("hunter2!", h);
        assertTrue(h.length() > 40, "hash looks too short to be PBKDF2 output: " + h);
    }

    @Test
    void verifyAcceptsCorrectPassword() {
        String h = PasswordUtil.hash("CorrectHorseBatteryStaple");
        assertTrue(PasswordUtil.verify("CorrectHorseBatteryStaple", h));
    }

    @Test
    void verifyRejectsWrongPassword() {
        String h = PasswordUtil.hash("CorrectHorseBatteryStaple");
        assertFalse(PasswordUtil.verify("correcthorsebatterystaple", h)); // case matters
        assertFalse(PasswordUtil.verify("",                            h));
        assertFalse(PasswordUtil.verify("totally-different",           h));
    }

    @Test
    void twoHashesOfTheSamePasswordDiffer() {
        // Same input must yield different output because the salt is random.
        // If these are equal, the salt is broken / static.
        String a = PasswordUtil.hash("same-pw");
        String b = PasswordUtil.hash("same-pw");
        assertNotEquals(a, b, "two hashes of the same password collided - salt is broken");
        assertTrue(PasswordUtil.verify("same-pw", a));
        assertTrue(PasswordUtil.verify("same-pw", b));
    }

    @Test
    void verifyHandlesGarbageStoredHashWithoutCrashing() {
        // A malformed stored value should be treated as "no match", not blow up.
        assertFalse(PasswordUtil.verify("anything", "not-a-real-hash"));
        assertFalse(PasswordUtil.verify("anything", ""));
        assertFalse(PasswordUtil.verify("anything", null));
    }
}
