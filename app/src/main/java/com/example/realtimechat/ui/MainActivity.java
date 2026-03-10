package com.example.realtimechat.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.realtimechat.R;
import com.example.realtimechat.data.FirestoreRefs;
import com.example.realtimechat.data.model.UserProfile;
import com.example.realtimechat.databinding.ActivityMainBinding;
import com.example.realtimechat.ui.adapter.UserAdapter;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MainActivity extends AppCompatActivity {
    private static final int REQ_NOTIFICATIONS = 1001;

    private ActivityMainBinding binding;
    private FirebaseAuth auth;
    private ListenerRegistration usersRegistration;
    private UserAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() == null) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }

        setSupportActionBar(binding.toolbar);
        binding.toolbar.inflateMenu(R.menu.menu_main);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_sign_out) {
                signOut();
                return true;
            }
            return false;
        });

        adapter = new UserAdapter(user -> {
            Intent intent = new Intent(this, ChatActivity.class);
            intent.putExtra(ChatActivity.EXTRA_PEER_UID, user.uid);
            intent.putExtra(ChatActivity.EXTRA_PEER_NAME, user.displayName != null ? user.displayName : user.email);
            startActivity(intent);
        });

        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        binding.users.setLayoutManager(layoutManager);
        binding.users.setHasFixedSize(true);
        binding.users.setItemViewCacheSize(30);
        binding.users.setAdapter(adapter);

        requestNotificationsIfNeeded();
        fetchAndStoreFcmToken();

        subscribeUsers();
    }

    @Override
    protected void onResume() {
        super.onResume();
        setPresence(true);
    }

    @Override
    protected void onPause() {
        setPresence(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (usersRegistration != null) {
            usersRegistration.remove();
            usersRegistration = null;
        }
        super.onDestroy();
    }

    private void subscribeUsers() {
        binding.progress.setVisibility(View.VISIBLE);
        String myUid = auth.getUid();

        usersRegistration = FirestoreRefs.users().addSnapshotListener((snap, e) -> {
            binding.progress.setVisibility(View.GONE);
            if (snap == null) {
                return;
            }

            List<UserProfile> users = new ArrayList<>();
            snap.getDocuments().forEach(doc -> {
                UserProfile user = doc.toObject(UserProfile.class);
                if (user == null) {
                    return;
                }
                user.uid = doc.getId();
                if (myUid != null && myUid.equals(user.uid)) {
                    return;
                }
                users.add(user);
            });
            adapter.submitList(users);
        });
    }

    private void fetchAndStoreFcmToken() {
        FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token -> {
            String uid = auth.getUid();
            if (uid == null || token == null || token.isEmpty()) {
                return;
            }
            Map<String, Object> update = new HashMap<>();
            update.put("fcmToken", token);
            FirestoreRefs.user(uid).set(update, com.google.firebase.firestore.SetOptions.merge());
        });
    }

    private void signOut() {
        setPresence(false);
        auth.signOut();
        startActivity(new Intent(this, AuthActivity.class));
        finish();
    }

    private void setPresence(boolean online) {
        String uid = auth.getUid();
        if (uid == null) {
            return;
        }
        Map<String, Object> update = new HashMap<>();
        update.put("online", online);
        update.put("lastSeen", FieldValue.serverTimestamp());
        FirestoreRefs.user(uid).set(update, com.google.firebase.firestore.SetOptions.merge());
    }

    private void requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) {
            return;
        }
    }
}

