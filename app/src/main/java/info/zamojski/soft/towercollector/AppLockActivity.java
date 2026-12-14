/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector;

import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import info.zamojski.soft.towercollector.security.AppLockManager;
import timber.log.Timber;

/**
 * PIN gate shown before {@link MainActivity} when the app lock is enabled.
 * Backing out leaves the app rather than bypassing the lock.
 */
public class AppLockActivity extends AppCompatActivity {

    private EditText pinField;
    private TextView errorText;
    private int attempts = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(MyApplication.getCurrentAppTheme());
        super.onCreate(savedInstanceState);
        // if the lock was turned off or already satisfied, don't block
        if (!AppLockManager.isLockedNow()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_app_lock);
        pinField = findViewById(R.id.app_lock_pin);
        errorText = findViewById(R.id.app_lock_error);
        Button unlockButton = findViewById(R.id.app_lock_unlock_button);

        unlockButton.setOnClickListener(v -> tryUnlock());
        pinField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                tryUnlock();
                return true;
            }
            return false;
        });

        // back button closes the app instead of revealing the protected screen
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishAffinity();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!AppLockManager.isLockedNow()) {
            finish();
        }
    }

    private void tryUnlock() {
        String pin = pinField.getText().toString();
        if (pin.isEmpty())
            return;
        if (AppLockManager.verifyPin(pin)) {
            Timber.d("tryUnlock(): Unlocked");
            setResult(RESULT_OK);
            finish();
        } else {
            attempts++;
            pinField.setText("");
            errorText.setText(R.string.app_lock_wrong_pin);
            errorText.setVisibility(TextView.VISIBLE);
            // small backoff to discourage repeated guessing
            if (attempts >= 5) {
                pinField.setEnabled(false);
                Toast.makeText(this, R.string.app_lock_too_many_attempts, Toast.LENGTH_LONG).show();
                pinField.postDelayed(() -> {
                    pinField.setEnabled(true);
                    attempts = 0;
                }, 15_000);
            }
        }
    }
}
