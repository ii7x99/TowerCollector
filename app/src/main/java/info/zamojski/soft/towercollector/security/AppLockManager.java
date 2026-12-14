/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import androidx.preference.PreferenceManager;

import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Arrays;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import timber.log.Timber;

/**
 * Optional PIN lock protecting the app from other people using the same phone (e.g. a child
 * who would otherwise open the app and disturb collected research data).
 * <p>
 * The PIN is never stored in clear: only a PBKDF2 hash with a random per-PIN salt is kept.
 * Unlock state lives in the process and clears after {@link #UNLOCK_TIMEOUT_MS} in the background,
 * so returning to the app later asks for the PIN again.
 */
public final class AppLockManager {

    // PBKDF2WithHmacSHA1 is available from API 10; the app's minSdk is 24.
    private static final String ALGORITHM = "PBKDF2WithHmacSHA1";
    private static final int ITERATIONS = 150_000;
    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_LENGTH_BYTES = 16;

    private static final String PREF_PIN_HASH = "app_lock_pin_hash";
    private static final String PREF_PIN_SALT = "app_lock_pin_salt";

    private static final long UNLOCK_TIMEOUT_MS = 60_000;

    private static volatile boolean unlocked = false;
    private static volatile long lockedAt = 0;

    private AppLockManager() {
    }

    private static SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(MyApplication.getApplication());
    }

    public static boolean isLockEnabled() {
        Context context = MyApplication.getApplication();
        boolean switchOn = prefs().getBoolean(context.getString(R.string.preferences_app_lock_enabled_key),
                context.getResources().getBoolean(R.bool.preferences_app_lock_enabled_default_value));
        return switchOn && isPinSet();
    }

    public static boolean isPinSet() {
        return prefs().contains(PREF_PIN_HASH) && prefs().contains(PREF_PIN_SALT);
    }

    /**
     * Stores a new PIN (as a salted hash). Does not enable the lock by itself.
     */
    public static boolean setPin(String pin) {
        try {
            byte[] salt = new byte[SALT_LENGTH_BYTES];
            new SecureRandom().nextBytes(salt);
            byte[] hash = hash(pin.toCharArray(), salt);
            prefs().edit()
                    .putString(PREF_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString(PREF_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                    .apply();
            return true;
        } catch (Exception ex) {
            Timber.e(ex, "setPin(): Failed to hash PIN");
            return false;
        }
    }

    public static void clearPin() {
        prefs().edit().remove(PREF_PIN_HASH).remove(PREF_PIN_SALT).apply();
        unlocked = false;
    }

    public static boolean verifyPin(String pin) {
        try {
            String saltB64 = prefs().getString(PREF_PIN_SALT, null);
            String hashB64 = prefs().getString(PREF_PIN_HASH, null);
            if (saltB64 == null || hashB64 == null)
                return false;
            byte[] salt = Base64.decode(saltB64, Base64.NO_WRAP);
            byte[] expected = Base64.decode(hashB64, Base64.NO_WRAP);
            byte[] actual = hash(pin.toCharArray(), salt);
            boolean ok = constantTimeEquals(expected, actual);
            if (ok)
                markUnlocked();
            return ok;
        } catch (Exception ex) {
            Timber.e(ex, "verifyPin(): Failed to verify PIN");
            return false;
        }
    }

    /**
     * True when the app must show the lock screen now.
     */
    public static boolean isLockedNow() {
        if (!isLockEnabled())
            return false;
        if (unlocked && (System.currentTimeMillis() - lockedAt) < UNLOCK_TIMEOUT_MS)
            return false;
        return true;
    }

    public static void markUnlocked() {
        unlocked = true;
        lockedAt = System.currentTimeMillis();
    }

    /**
     * Call when the app goes to the background, so the timeout starts counting.
     */
    public static void onEnterBackground() {
        if (unlocked)
            lockedAt = System.currentTimeMillis();
    }

    /**
     * Forget the unlock immediately (e.g. after disabling and re-enabling).
     */
    public static void relock() {
        unlocked = false;
    }

    private static byte[] hash(char[] pin, byte[] salt) throws Exception {
        KeySpec spec = new PBEKeySpec(pin, salt, ITERATIONS, KEY_LENGTH_BITS);
        SecretKeyFactory factory = SecretKeyFactory.getInstance(ALGORITHM);
        return factory.generateSecret(spec).getEncoded();
    }

    private static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a.length != b.length)
            return false;
        int result = 0;
        for (int i = 0; i < a.length; i++)
            result |= a[i] ^ b[i];
        return result == 0;
    }
}
