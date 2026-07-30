package com.example.realtimechat.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.realtimechat.R;
import com.example.realtimechat.data.E2EEncryptionManager;
import com.example.realtimechat.data.FirestoreRefs;
import com.example.realtimechat.data.model.UserProfile;
import com.example.realtimechat.databinding.ActivityMainBinding;
import com.example.realtimechat.ui.adapter.UserAdapter;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.imageview.ShapeableImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.net.Uri;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;
import android.view.Menu;
import android.view.MenuItem;
import android.provider.ContactsContract;
import android.database.Cursor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MainActivity extends AppCompatActivity {
    private static final int REQ_NOTIFICATIONS = 1001;
    private static final int REQ_CONTACTS = 1002;

    private ActivityMainBinding binding;
    private FirebaseAuth auth;
    private ListenerRegistration usersRegistration;
    private UserAdapter adapter;
    private BottomSheetDialog profileDialog;
    private ActivityResultLauncher<String> pickAvatarLauncher;
    private Uri selectedAvatarUri;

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
        binding.btnSyncContacts.setOnClickListener(v -> syncContacts());
        binding.fabNewChat.setOnClickListener(v -> showNewChatDialog());

        pickAvatarLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null && profileDialog != null && profileDialog.isShowing()) {
                selectedAvatarUri = uri;
                ShapeableImageView iv = profileDialog.findViewById(R.id.ivProfileAvatar);
                TextView tv = profileDialog.findViewById(R.id.tvProfileInitials);
                if (iv != null && tv != null) {
                    iv.setVisibility(View.VISIBLE);
                    tv.setVisibility(View.GONE);
                    iv.setImageURI(uri);
                }
            }
        });

        adapter = new UserAdapter(user -> {
            Intent intent = new Intent(this, ChatActivity.class);
            intent.putExtra(ChatActivity.EXTRA_PEER_UID, user.uid);
            intent.putExtra(ChatActivity.EXTRA_PEER_NAME, user.displayName != null ? user.displayName : user.phoneNumber);
            startActivity(intent);
        });

        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        binding.users.setLayoutManager(layoutManager);
        binding.users.setHasFixedSize(true);
        binding.users.setItemViewCacheSize(30);
        binding.users.setAdapter(adapter);

        requestNotificationsIfNeeded();
        fetchAndStoreFcmToken();
        E2EEncryptionManager.ensureKeysGeneratedAndUploaded(this, auth.getUid());
        seedDemoUser();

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
        if (usersRegistration != null) {
            usersRegistration.remove();
            usersRegistration = null;
        }

        binding.progress.setVisibility(View.VISIBLE);
        String myUid = auth.getUid();

        // Check contacts permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            binding.progress.setVisibility(View.GONE);
            binding.emptyState.setVisibility(View.VISIBLE);
            binding.users.setVisibility(View.GONE);
            binding.tvEmptyDesc.setText("Grant contacts permission to sync your friends who are on this platform.");
            binding.btnSyncContacts.setVisibility(View.VISIBLE);
            adapter.submitList(new ArrayList<>());
            return;
        }

        List<String> contactPhones = getContactPhoneNumbers();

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
                if (user.phoneNumber != null && isPhoneNumberMatch(user.phoneNumber, contactPhones)) {
                    users.add(user);
                }
            });

            adapter.submitList(users);

            if (users.isEmpty()) {
                binding.emptyState.setVisibility(View.VISIBLE);
                binding.users.setVisibility(View.GONE);
                binding.tvEmptyDesc.setText("None of your contacts are registered on RealTimeChat yet. Add their phone numbers to your contacts to start chatting!");
                binding.btnSyncContacts.setVisibility(View.GONE);
            } else {
                binding.emptyState.setVisibility(View.GONE);
                binding.users.setVisibility(View.VISIBLE);
            }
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



    private void showProfileSettings() {
        String myUid = auth.getUid();
        if (myUid == null) return;

        profileDialog = new BottomSheetDialog(this);
        profileDialog.setContentView(R.layout.dialog_profile);

        ShapeableImageView ivProfileAvatar = profileDialog.findViewById(R.id.ivProfileAvatar);
        TextView tvProfileInitials = profileDialog.findViewById(R.id.tvProfileInitials);
        com.google.android.material.textfield.TextInputEditText etDisplayName = profileDialog.findViewById(R.id.etDisplayName);
        com.google.android.material.button.MaterialButton btnSaveProfile = profileDialog.findViewById(R.id.btnSaveProfile);
        ProgressBar profileProgress = profileDialog.findViewById(R.id.profileProgress);
        View avatarContainer = profileDialog.findViewById(R.id.avatarContainer);

        selectedAvatarUri = null;

        FirestoreRefs.user(myUid).get().addOnSuccessListener(doc -> {
            if (!profileDialog.isShowing()) return;
            UserProfile myProfile = doc.toObject(UserProfile.class);
            if (myProfile != null) {
                String name = myProfile.displayName != null && !myProfile.displayName.isEmpty() ? myProfile.displayName : myProfile.phoneNumber;
                if (etDisplayName != null) {
                    etDisplayName.setText(myProfile.displayName != null ? myProfile.displayName : "");
                }

                String initials = "?";
                if (name != null && name.length() > 0) {
                    initials = name.substring(0, 1).toUpperCase(java.util.Locale.getDefault());
                }
                if (tvProfileInitials != null) {
                    tvProfileInitials.setText(initials);
                    int[] colors = {0xFF007AFF, 0xFF34C759, 0xFFFF9500, 0xFFAF52DE, 0xFFFF2D55, 0xFF5856D6, 0xFFFFCC00};
                    int colorIndex = Math.abs(name != null ? name.hashCode() : 0) % colors.length;
                    tvProfileInitials.getBackground().setTint(colors[colorIndex]);
                }

                if (myProfile.profileImageUrl != null && !myProfile.profileImageUrl.isEmpty()) {
                    if (ivProfileAvatar != null && tvProfileInitials != null) {
                        ivProfileAvatar.setVisibility(View.VISIBLE);
                        tvProfileInitials.setVisibility(View.GONE);
                        com.bumptech.glide.Glide.with(this)
                                .load(myProfile.profileImageUrl)
                                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                                .into(ivProfileAvatar);
                    }
                }
            }
        });

        if (avatarContainer != null) {
            avatarContainer.setOnClickListener(v -> pickAvatarLauncher.launch("image/*"));
        }

        if (btnSaveProfile != null) {
            btnSaveProfile.setOnClickListener(v -> {
                String newName = etDisplayName != null && etDisplayName.getText() != null ? etDisplayName.getText().toString().trim() : "";
                if (newName.isEmpty()) {
                    Toast.makeText(this, "Display name cannot be empty", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (btnSaveProfile != null) btnSaveProfile.setEnabled(false);
                if (profileProgress != null) profileProgress.setVisibility(View.VISIBLE);

                if (selectedAvatarUri != null) {
                    StorageReference ref = FirebaseStorage.getInstance().getReference()
                            .child("profile_images")
                            .child(myUid + ".jpg");

                    ref.putFile(selectedAvatarUri)
                            .continueWithTask(task -> ref.getDownloadUrl())
                            .addOnSuccessListener(downloadUri -> {
                                Map<String, Object> update = new HashMap<>();
                                update.put("displayName", newName);
                                update.put("profileImageUrl", downloadUri.toString());

                                FirestoreRefs.user(myUid).set(update, com.google.firebase.firestore.SetOptions.merge())
                                        .addOnSuccessListener(aVoid -> {
                                            if (profileDialog != null) profileDialog.dismiss();
                                            Toast.makeText(this, "Profile updated successfully", Toast.LENGTH_SHORT).show();
                                        })
                                        .addOnFailureListener(e -> {
                                            if (btnSaveProfile != null) btnSaveProfile.setEnabled(true);
                                            if (profileProgress != null) profileProgress.setVisibility(View.GONE);
                                            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                                        });
                            })
                            .addOnFailureListener(e -> {
                                if (btnSaveProfile != null) btnSaveProfile.setEnabled(true);
                                if (profileProgress != null) profileProgress.setVisibility(View.GONE);
                                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                            });
                } else {
                    Map<String, Object> update = new HashMap<>();
                    update.put("displayName", newName);

                    FirestoreRefs.user(myUid).set(update, com.google.firebase.firestore.SetOptions.merge())
                            .addOnSuccessListener(aVoid -> {
                                if (profileDialog != null) profileDialog.dismiss();
                                Toast.makeText(this, "Profile updated successfully", Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(e -> {
                                if (btnSaveProfile != null) btnSaveProfile.setEnabled(true);
                                if (profileProgress != null) profileProgress.setVisibility(View.GONE);
                                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                            });
                }
            });
        }

        profileDialog.show();
    }

    private void syncContacts() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            subscribeUsers();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS);
        }
    }

    private List<String> getContactPhoneNumbers() {
        List<String> numbers = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return numbers;
        }
        Cursor cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, null);
        if (cursor != null) {
            while (cursor.moveToNext()) {
                int index = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                if (index >= 0) {
                    String number = cursor.getString(index);
                    if (number != null) {
                        String normalized = number.replaceAll("[^0-9+]", "");
                        if (!normalized.isEmpty()) {
                            numbers.add(normalized);
                        }
                    }
                }
            }
            cursor.close();
        }
        return numbers;
    }

    private boolean isPhoneNumberMatch(String userPhone, List<String> contactPhones) {
        if (userPhone == null || userPhone.isEmpty()) return false;
        String cleanUserPhone = userPhone.replaceAll("[^0-9]", "");
        for (String contactPhone : contactPhones) {
            String cleanContactPhone = contactPhone.replaceAll("[^0-9]", "");
            if (cleanUserPhone.equals(cleanContactPhone)) {
                return true;
            }
            if (cleanUserPhone.length() >= 10 && cleanContactPhone.length() >= 10) {
                String suffixUser = cleanUserPhone.substring(cleanUserPhone.length() - 10);
                String suffixContact = cleanContactPhone.substring(cleanContactPhone.length() - 10);
                if (suffixUser.equals(suffixContact)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_sign_out) {
            signOut();
            return true;
        } else if (item.getItemId() == R.id.action_profile) {
            showProfileSettings();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) {
            return;
        } else if (requestCode == REQ_CONTACTS) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                subscribeUsers();
            } else {
                Toast.makeText(this, "Permission denied. Cannot sync contacts.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void seedDemoUser() {
        String demoUid = "demo_peer";
        FirestoreRefs.user(demoUid).get().addOnSuccessListener(doc -> {
            if (!doc.exists()) {
                try {
                    java.security.KeyPairGenerator kpg = java.security.KeyPairGenerator.getInstance("EC");
                    kpg.initialize(256);
                    java.security.KeyPair kp = kpg.generateKeyPair();
                    String pubStr = Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP);
                    String privStr = Base64.encodeToString(kp.getPrivate().getEncoded(), Base64.NO_WRAP);

                    Map<String, Object> demoUser = new HashMap<>();
                    demoUser.put("uid", demoUid);
                    demoUser.put("phoneNumber", "+15550100002");
                    demoUser.put("displayName", "Demo Peer (Testing Bot)");
                    demoUser.put("online", true);
                    demoUser.put("lastSeen", com.google.firebase.firestore.FieldValue.serverTimestamp());
                    demoUser.put("publicKey", pubStr);
                    demoUser.put("demoPrivateKey", privStr);

                    FirestoreRefs.user(demoUid).set(demoUser, com.google.firebase.firestore.SetOptions.merge());
                } catch (Exception e) {
                    Log.e("DemoSeed", "Error seeding demo user", e);
                }
            }
        });
    }

    private void showNewChatDialog() {
        android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("e.g. +1 555-010-0002");
        input.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        input.setPadding(48, 32, 48, 32);

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Start Chat")
                .setMessage("Enter the registered phone number of the contact:")
                .setView(input)
                .setPositiveButton("Chat", (dialog, which) -> {
                    String numberStr = input.getText().toString().trim();
                    if (numberStr.isEmpty()) return;
                    
                    String normalizedInput = numberStr.replaceAll("[^0-9]", "");
                    
                    binding.progress.setVisibility(View.VISIBLE);
                    FirestoreRefs.users().get().addOnSuccessListener(snap -> {
                        binding.progress.setVisibility(View.GONE);
                        if (snap == null) return;
                        
                        java.util.List<String> registeredNumbers = new java.util.ArrayList<>();
                        UserProfile matchedUser = null;
                        for (com.google.firebase.firestore.DocumentSnapshot doc : snap.getDocuments()) {
                            UserProfile user = doc.toObject(UserProfile.class);
                            if (user == null) continue;
                            user.uid = doc.getId();
                            
                            if (user.phoneNumber != null) {
                                registeredNumbers.add(user.phoneNumber);
                            }
                            
                            if (auth.getUid() != null && auth.getUid().equals(user.uid)) {
                                continue;
                            }
                            
                            if (user.phoneNumber != null) {
                                String cleanUser = user.phoneNumber.replaceAll("[^0-9]", "");
                                int lenUser = cleanUser.length();
                                int lenInput = normalizedInput.length();
                                int matchLength = Math.min(lenUser, lenInput);
                                if (matchLength >= 7) {
                                    String suffixUser = cleanUser.substring(lenUser - matchLength);
                                    String suffixInput = normalizedInput.substring(lenInput - matchLength);
                                    if (suffixUser.equals(suffixInput)) {
                                        matchedUser = user;
                                        break;
                                    }
                                } else if (cleanUser.equals(normalizedInput)) {
                                    matchedUser = user;
                                    break;
                                }
                            }
                        }
                        
                        if (matchedUser != null) {
                            Intent intent = new Intent(this, ChatActivity.class);
                            intent.putExtra(ChatActivity.EXTRA_PEER_UID, matchedUser.uid);
                            intent.putExtra(ChatActivity.EXTRA_PEER_NAME, matchedUser.displayName != null ? matchedUser.displayName : matchedUser.phoneNumber);
                            startActivity(intent);
                        } else {
                            String msg = "No user found with this phone number.\nRegistered in DB: " + registeredNumbers.toString();
                            Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                        }
                    }).addOnFailureListener(e -> {
                        binding.progress.setVisibility(View.GONE);
                        Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}

