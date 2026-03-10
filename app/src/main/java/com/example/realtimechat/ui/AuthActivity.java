package com.example.realtimechat.ui;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.realtimechat.R;
import com.example.realtimechat.data.FirestoreRefs;
import com.example.realtimechat.databinding.ActivityAuthBinding;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class AuthActivity extends AppCompatActivity {
    private ActivityAuthBinding binding;
    private FirebaseAuth auth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAuthBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        auth = FirebaseAuth.getInstance();

        binding.signIn.setOnClickListener(v -> signIn());
        binding.createAccount.setOnClickListener(v -> createAccount());
    }

    private void signIn() {
        AuthInput input = readAndValidate();
        if (input == null) {
            return;
        }

        setLoading(true);
        auth.signInWithEmailAndPassword(input.email, input.password)
                .addOnSuccessListener(result -> {
                    setLoading(false);
                    ensureUserDocument();
                    startActivity(new Intent(this, MainActivity.class));
                    finish();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic), Toast.LENGTH_LONG).show();
                });
    }

    private void createAccount() {
        AuthInput input = readAndValidate();
        if (input == null) {
            return;
        }

        setLoading(true);
        auth.createUserWithEmailAndPassword(input.email, input.password)
                .addOnSuccessListener(result -> {
                    setLoading(false);
                    ensureUserDocument();
                    startActivity(new Intent(this, MainActivity.class));
                    finish();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic), Toast.LENGTH_LONG).show();
                });
    }

    private void ensureUserDocument() {
        String uid = auth.getUid();
        String email = auth.getCurrentUser() != null ? auth.getCurrentUser().getEmail() : null;
        if (uid == null) {
            return;
        }

        Map<String, Object> doc = new HashMap<>();
        doc.put("uid", uid);
        if (email != null) {
            doc.put("email", email);
            doc.put("displayName", defaultDisplayName(email));
        }
        doc.put("online", true);
        doc.put("lastSeen", FieldValue.serverTimestamp());

        FirestoreRefs.user(uid).set(doc, SetOptions.merge());
    }

    private void setLoading(boolean loading) {
        binding.progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.signIn.setEnabled(!loading);
        binding.createAccount.setEnabled(!loading);
        binding.email.setEnabled(!loading);
        binding.password.setEnabled(!loading);
    }

    private AuthInput readAndValidate() {
        binding.emailLayout.setError(null);
        binding.passwordLayout.setError(null);

        String email = binding.email.getText() != null ? binding.email.getText().toString().trim() : "";
        String password = binding.password.getText() != null ? binding.password.getText().toString() : "";

        boolean valid = true;
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.emailLayout.setError(getString(R.string.error_invalid_email));
            valid = false;
        }
        if (password.length() < 6) {
            binding.passwordLayout.setError(getString(R.string.error_invalid_password));
            valid = false;
        }

        if (!valid) {
            return null;
        }
        return new AuthInput(email, password);
    }

    private String defaultDisplayName(String email) {
        int at = email.indexOf('@');
        String base = at > 0 ? email.substring(0, at) : email;
        return base.substring(0, 1).toUpperCase(Locale.getDefault()) + base.substring(1);
    }

    private static final class AuthInput {
        final String email;
        final String password;

        AuthInput(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }
}

