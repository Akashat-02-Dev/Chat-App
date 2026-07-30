package com.example.realtimechat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.realtimechat.R;
import com.example.realtimechat.data.FirestoreRefs;
import com.example.realtimechat.databinding.ActivityAuthBinding;
import com.google.firebase.FirebaseException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class AuthActivity extends AppCompatActivity {
    private ActivityAuthBinding binding;
    private FirebaseAuth auth;

    private String verificationId;
    private PhoneAuthProvider.ForceResendingToken resendToken;
    private CountDownTimer countDownTimer;
    private boolean isVerificationInProgress = false;

    private final PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks =
            new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                @Override
                public void onVerificationCompleted(@NonNull PhoneAuthCredential credential) {
                    setLoading(false);
                    isVerificationInProgress = false;
                    // Auto-retrieval or instant validation succeeded
                    signInWithPhoneAuthCredential(credential);
                }

                @Override
                public void onVerificationFailed(@NonNull FirebaseException e) {
                    setLoading(false);
                    isVerificationInProgress = false;
                    Toast.makeText(AuthActivity.this, e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic), Toast.LENGTH_LONG).show();
                }

                @Override
                public void onCodeSent(@NonNull String verificationId, @NonNull PhoneAuthProvider.ForceResendingToken token) {
                    setLoading(false);
                    isVerificationInProgress = false;
                    AuthActivity.this.verificationId = verificationId;
                    AuthActivity.this.resendToken = token;

                    // Switch layout states to OTP Verification
                    binding.layoutPhoneEntry.setVisibility(View.GONE);
                    binding.layoutOtpVerification.setVisibility(View.VISIBLE);
                    
                    String phone = getFullPhoneNumber();
                    binding.tvOtpSubtitle.setText(String.format("Enter the 6-digit OTP code sent to %s.", phone));

                    startResendTimer();
                    Toast.makeText(AuthActivity.this, "Verification code sent!", Toast.LENGTH_SHORT).show();
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAuthBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        auth = FirebaseAuth.getInstance();

        binding.btnSendOtp.setOnClickListener(v -> sendVerificationCode());
        binding.btnVerifyOtp.setOnClickListener(v -> verifyOtpCode());
        binding.tvChangeNumber.setOnClickListener(v -> changePhoneNumber());
    }

    @Override
    protected void onDestroy() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
        super.onDestroy();
    }

    private void sendVerificationCode() {
        String phone = getFullPhoneNumber();
        if (TextUtils.isEmpty(phone) || phone.length() < 10) {
            binding.phoneNumberLayout.setError("Enter a valid phone number");
            return;
        }
        binding.phoneNumberLayout.setError(null);

        setLoading(true);
        isVerificationInProgress = true;

        PhoneAuthOptions options = PhoneAuthOptions.newBuilder(auth)
                .setPhoneNumber(phone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(this)
                .setCallbacks(callbacks)
                .build();

        PhoneAuthProvider.verifyPhoneNumber(options);
    }

    private void verifyOtpCode() {
        String code = binding.etOtpCode.getText() != null ? binding.etOtpCode.getText().toString().trim() : "";
        if (TextUtils.isEmpty(code) || code.length() < 6) {
            binding.otpCodeLayout.setError("Enter the 6-digit OTP code");
            return;
        }
        binding.otpCodeLayout.setError(null);

        if (verificationId == null) {
            Toast.makeText(this, "Session expired. Request a new code.", Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        PhoneAuthCredential credential = PhoneAuthProvider.getCredential(verificationId, code);
        signInWithPhoneAuthCredential(credential);
    }

    private void signInWithPhoneAuthCredential(PhoneAuthCredential credential) {
        auth.signInWithCredential(credential)
                .addOnSuccessListener(result -> {
                    setLoading(false);
                    ensureUserDocument();
                    startActivity(new Intent(AuthActivity.this, MainActivity.class));
                    finish();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(AuthActivity.this, e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic), Toast.LENGTH_LONG).show();
                });
    }

    private void changePhoneNumber() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
        binding.layoutOtpVerification.setVisibility(View.GONE);
        binding.layoutPhoneEntry.setVisibility(View.VISIBLE);
        binding.etOtpCode.setText("");
        verificationId = null;
    }

    private void ensureUserDocument() {
        String uid = auth.getUid();
        String phone = auth.getCurrentUser() != null ? auth.getCurrentUser().getPhoneNumber() : null;
        if (uid == null) {
            return;
        }

        Map<String, Object> doc = new HashMap<>();
        doc.put("uid", uid);
        if (phone != null) {
            doc.put("phoneNumber", phone);
            doc.put("displayName", defaultDisplayName(phone));
        }
        doc.put("online", true);
        doc.put("lastSeen", FieldValue.serverTimestamp());

        FirestoreRefs.user(uid).set(doc, SetOptions.merge());
    }

    private void startResendTimer() {
        binding.tvResendTimer.setEnabled(false);
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }

        countDownTimer = new CountDownTimer(30000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                binding.tvResendTimer.setText(String.format(Locale.getDefault(), "Resend code in %ds", millisUntilFinished / 1000));
            }

            @Override
            public void onFinish() {
                binding.tvResendTimer.setText("Resend OTP Code");
                binding.tvResendTimer.setEnabled(true);
                binding.tvResendTimer.setOnClickListener(v -> resendVerificationCode());
            }
        }.start();
    }

    private void resendVerificationCode() {
        String phone = getFullPhoneNumber();
        if (TextUtils.isEmpty(phone) || resendToken == null) {
            Toast.makeText(this, "Session error, try again.", Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        PhoneAuthOptions options = PhoneAuthOptions.newBuilder(auth)
                .setPhoneNumber(phone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(this)
                .setCallbacks(callbacks)
                .setForceResendingToken(resendToken)
                .build();

        PhoneAuthProvider.verifyPhoneNumber(options);
    }

    private String getFullPhoneNumber() {
        String country = binding.etCountryCode.getText() != null ? binding.etCountryCode.getText().toString().trim() : "";
        String number = binding.etPhoneNumber.getText() != null ? binding.etPhoneNumber.getText().toString().trim() : "";

        if (TextUtils.isEmpty(number)) {
            return "";
        }
        if (!country.startsWith("+")) {
            country = "+" + country;
        }
        return country + number;
    }

    private void setLoading(boolean loading) {
        binding.authProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSendOtp.setEnabled(!loading);
        binding.btnVerifyOtp.setEnabled(!loading);
        binding.etCountryCode.setEnabled(!loading);
        binding.etPhoneNumber.setEnabled(!loading);
        binding.etOtpCode.setEnabled(!loading);
        binding.tvChangeNumber.setEnabled(!loading);
    }

    private String defaultDisplayName(String phone) {
        if (phone.length() >= 5) {
            return "User " + phone.substring(phone.length() - 5);
        }
        return "User " + phone;
    }
}
