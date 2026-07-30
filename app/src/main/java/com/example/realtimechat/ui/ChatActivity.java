package com.example.realtimechat.ui;

import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Toast;
import android.widget.TextView;
import android.os.Handler;
import android.os.Looper;
import com.google.firebase.firestore.FieldValue;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.realtimechat.R;
import com.example.realtimechat.data.ChatIds;
import com.example.realtimechat.data.E2EEncryptionManager;
import com.example.realtimechat.data.FirestoreRefs;
import com.example.realtimechat.data.model.ChatMessage;
import com.example.realtimechat.data.model.UserProfile;
import com.example.realtimechat.databinding.ActivityChatBinding;
import com.example.realtimechat.ui.adapter.MessageAdapter;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.SecretKey;

public final class ChatActivity extends AppCompatActivity {
    public static final String EXTRA_PEER_UID = "peer_uid";
    public static final String EXTRA_PEER_NAME = "peer_name";

    private ActivityChatBinding binding;
    private FirebaseAuth auth;
    private ListenerRegistration messagesRegistration;
    private ListenerRegistration peerRegistration;
    private ListenerRegistration chatRegistration;
    private MessageAdapter adapter;
    private ActivityResultLauncher<String> pickImageLauncher;

    private String peerUid;
    private String peerName;
    private String chatId;
    private SecretKey sharedKey;

    private String peerPresenceStatus = "offline";
    private boolean isPeerTyping = false;
    private boolean isCurrentlyTyping = false;
    private final android.os.Handler typingHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable typingTimeoutRunnable;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() == null) {
            finish();
            return;
        }

        peerUid = getIntent().getStringExtra(EXTRA_PEER_UID);
        peerName = getIntent().getStringExtra(EXTRA_PEER_NAME);
        if (TextUtils.isEmpty(peerUid)) {
            finish();
            return;
        }

        String myUid = auth.getUid();
        if (myUid == null) {
            finish();
            return;
        }

        // Ensure local E2EE keys are present for the current user
        E2EEncryptionManager.ensureKeysGeneratedAndUploaded(this, myUid);

        chatId = ChatIds.forUsers(myUid, peerUid);

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false); // custom layout handles it
        }
        binding.toolbar.setNavigationIcon(android.R.drawable.ic_menu_close_clear_cancel);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        subscribePeerStatus();
        subscribeChatMetadata();

        adapter = new MessageAdapter(myUid);
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        binding.recyclerViewMessages.setLayoutManager(layoutManager);
        binding.recyclerViewMessages.setHasFixedSize(true);
        binding.recyclerViewMessages.setItemViewCacheSize(80);
        binding.recyclerViewMessages.setAdapter(adapter);

        pickImageLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(), this::onImagePicked);

        binding.btnSend.setOnClickListener(v -> sendText());
        binding.btnPickImage.setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        // Setup text watcher for typing status updates
        binding.etMessageInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (sharedKey == null) return; // only update typing after handshake succeeds

                if (!isCurrentlyTyping && s.length() > 0) {
                    isCurrentlyTyping = true;
                    setTypingStatus(true);
                }

                typingHandler.removeCallbacks(typingTimeoutRunnable);
                typingTimeoutRunnable = () -> {
                    isCurrentlyTyping = false;
                    setTypingStatus(false);
                };
                typingHandler.postDelayed(typingTimeoutRunnable, 3000);
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (s.length() == 0 && isCurrentlyTyping) {
                    isCurrentlyTyping = false;
                    typingHandler.removeCallbacks(typingTimeoutRunnable);
                    setTypingStatus(false);
                }
            }
        });
    }

    @Override
    protected void onPause() {
        setTypingStatus(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (messagesRegistration != null) {
            messagesRegistration.remove();
            messagesRegistration = null;
        }
        if (peerRegistration != null) {
            peerRegistration.remove();
            peerRegistration = null;
        }
        if (chatRegistration != null) {
            chatRegistration.remove();
            chatRegistration = null;
        }
        typingHandler.removeCallbacks(typingTimeoutRunnable);
        super.onDestroy();
    }

    private void subscribePeerStatus() {
        peerRegistration = FirestoreRefs.user(peerUid).addSnapshotListener((snap, e) -> {
            if (snap == null) {
                return;
            }
            UserProfile profile = snap.toObject(UserProfile.class);
            if (profile == null) {
                return;
            }

            // Set peer name in custom toolbar title
            String name = profile.displayName != null && !profile.displayName.isEmpty() ? profile.displayName : profile.phoneNumber;
            TextView tvTitle = binding.toolbar.findViewById(R.id.tvToolbarTitle);
            if (tvTitle != null) {
                tvTitle.setText(name != null ? name : "");
            }

            // Set peer initials and colored avatar background
            TextView tvInitials = binding.toolbar.findViewById(R.id.tvToolbarInitials);
            if (tvInitials != null) {
                String initials = "?";
                if (name != null && name.length() > 0) {
                    initials = name.substring(0, 1).toUpperCase(java.util.Locale.getDefault());
                }
                tvInitials.setText(initials);
                int[] colors = {0xFF007AFF, 0xFF34C759, 0xFFFF9500, 0xFFAF52DE, 0xFFFF2D55, 0xFF5856D6, 0xFFFFCC00};
                int colorIndex = Math.abs(name != null ? name.hashCode() : 0) % colors.length;
                tvInitials.getBackground().setTint(colors[colorIndex]);
            }

            // Set peer avatar image from storage URL
            com.google.android.material.imageview.ShapeableImageView ivAvatar = binding.toolbar.findViewById(R.id.ivToolbarAvatar);
            if (ivAvatar != null && tvInitials != null) {
                if (profile.profileImageUrl != null && !profile.profileImageUrl.isEmpty()) {
                    ivAvatar.setVisibility(View.VISIBLE);
                    tvInitials.setVisibility(View.GONE);
                    com.bumptech.glide.Glide.with(this)
                            .load(profile.profileImageUrl)
                            .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                            .into(ivAvatar);
                } else {
                    ivAvatar.setVisibility(View.GONE);
                    tvInitials.setVisibility(View.VISIBLE);
                }
            }

            // Set peer presence text
            if (Boolean.TRUE.equals(profile.online)) {
                peerPresenceStatus = getString(R.string.online);
            } else if (profile.lastSeen != null) {
                java.util.Date date = profile.lastSeen.toDate();
                String formatted = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(date);
                peerPresenceStatus = getString(R.string.last_seen, formatted);
            } else {
                peerPresenceStatus = getString(R.string.offline);
            }

            if (profile.publicKey != null && !profile.publicKey.isEmpty()) {
                setupSharedKey(profile.publicKey);
            }
            updateToolbarSubtitle();
        });
    }

    private void subscribeChatMetadata() {
        chatRegistration = FirestoreRefs.chat(chatId).addSnapshotListener((snap, e) -> {
            if (snap == null) return;
            Map<String, Object> typingMap = (Map<String, Object>) snap.get("typing");
            if (typingMap != null) {
                Boolean typing = (Boolean) typingMap.get(peerUid);
                isPeerTyping = Boolean.TRUE.equals(typing);
            } else {
                isPeerTyping = false;
            }
            updateToolbarSubtitle();
        });
    }

    private void updateToolbarSubtitle() {
        TextView tvSubtitle = binding.toolbar.findViewById(R.id.tvToolbarSubtitle);
        if (tvSubtitle == null) return;

        String baseSecurity = (sharedKey != null) ? "🔒 Secure" : "⚠️ Unencrypted";
        if (isPeerTyping) {
            tvSubtitle.setText(baseSecurity + " • typing...");
        } else {
            tvSubtitle.setText(baseSecurity + " • " + peerPresenceStatus);
        }
    }

    private void setTypingStatus(boolean typing) {
        String myUid = auth.getUid();
        if (myUid == null || chatId == null) return;
        Map<String, Object> update = new HashMap<>();
        update.put("typing." + myUid, typing);
        FirestoreRefs.chat(chatId).set(update, com.google.firebase.firestore.SetOptions.merge());
    }

    private void setupSharedKey(String peerPublicKeyStr) {
        if (sharedKey != null) return;
        try {
            java.security.PrivateKey privateKey = E2EEncryptionManager.getLocalPrivateKey(this);
            java.security.PublicKey peerPublicKey = E2EEncryptionManager.stringToPublicKey(peerPublicKeyStr);
            sharedKey = E2EEncryptionManager.deriveSharedKey(privateKey, peerPublicKey);

            // Shared key obtained, load message history now
            subscribeMessages();
            updateToolbarSubtitle();
        } catch (Exception e) {
            Log.e("ChatActivity", "Failed to derive shared key", e);
            Toast.makeText(this, "E2EE Handshake failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void subscribeMessages() {
        if (sharedKey == null) {
            return;
        }
        Query query = FirestoreRefs.messages(chatId).orderBy("createdAt").limitToLast(200);
        messagesRegistration = query.addSnapshotListener((snap, e) -> {
            if (snap == null) {
                return;
            }

            List<ChatMessage> messages = new ArrayList<>();
            snap.getDocuments().forEach(doc -> {
                ChatMessage m = doc.toObject(ChatMessage.class);
                if (m == null) {
                    return;
                }
                m.id = doc.getId();

                // Decrypt message details
                try {
                    if ("text".equals(m.type) && m.text != null && !m.text.isEmpty()) {
                        m.text = E2EEncryptionManager.decrypt(m.text, sharedKey);
                    } else if ("image".equals(m.type)) {
                        if (m.text != null && !m.text.isEmpty()) {
                            m.text = E2EEncryptionManager.decrypt(m.text, sharedKey);
                        }
                        if (m.imageUrl != null && !m.imageUrl.isEmpty()) {
                            m.imageUrl = E2EEncryptionManager.decrypt(m.imageUrl, sharedKey);
                        }
                    }
                } catch (Exception ex) {
                    Log.e("ChatActivity", "Error decrypting message " + m.id, ex);
                    m.text = "[Decryption Failed]";
                }

                messages.add(m);
            });

            adapter.submitList(messages, () -> binding.recyclerViewMessages.scrollToPosition(Math.max(0, messages.size() - 1)));
            simulateBotResponseIfNeeded(messages);
            markSeenIfNeeded(snap.getDocuments());
        });
    }

    private void simulateBotResponseIfNeeded(List<ChatMessage> messages) {
        if (!"demo_peer".equals(peerUid) || messages.isEmpty()) {
            return;
        }

        // Find the last message
        ChatMessage lastMessage = messages.get(messages.size() - 1);
        
        // If the last message is sent by me, and it hasn't been replied to yet, trigger bot response
        if (auth.getUid() != null && auth.getUid().equals(lastMessage.senderId)) {
            String lastMsgId = lastMessage.id;
            if (lastMsgId == null) return;
            
            // To prevent double replies, save the last replied message ID in preferences
            android.content.SharedPreferences prefs = getSharedPreferences("bot_replies", MODE_PRIVATE);
            if (lastMsgId.equals(prefs.getString("last_replied_" + chatId, ""))) {
                return;
            }
            prefs.edit().putString("last_replied_" + chatId, lastMsgId).apply();

            // 1. Mark the message as read after 1 second
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                FirestoreRefs.messages(chatId).document(lastMsgId).update("seenAt", FieldValue.serverTimestamp());
            }, 1000);

            // 2. Set typing to true
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                FirestoreRefs.chat(chatId).update("typing.demo_peer", true);
            }, 1500);

            // 3. Send encrypted reply after 4 seconds
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                FirestoreRefs.chat(chatId).update("typing.demo_peer", false);
                
                FirestoreRefs.user("demo_peer").get().addOnSuccessListener(doc -> {
                    String botPrivStr = doc.getString("demoPrivateKey");
                    String userPubStr = doc.getString("publicKey");
                    if (botPrivStr == null || userPubStr == null) {
                        return;
                    }
                    try {
                        java.security.PrivateKey botPrivKey = E2EEncryptionManager.stringToPrivateKey(botPrivStr);
                        java.security.PublicKey userPubKey = E2EEncryptionManager.stringToPublicKey(userPubStr);
                        javax.crypto.SecretKey botSharedKey = E2EEncryptionManager.deriveSharedKey(botPrivKey, userPubKey);

                        String userDecryptedText = E2EEncryptionManager.decrypt(lastMessage.text, sharedKey);
                        String botReplyText = "🔒 Secure E2EE Reply: I received your message: \"" + userDecryptedText + "\"";

                        String encryptedReply = E2EEncryptionManager.encrypt(botReplyText, botSharedKey);

                        ChatMessage reply = new ChatMessage();
                        reply.senderId = "demo_peer";
                        reply.receiverId = auth.getUid();
                        reply.type = "text";
                        reply.text = encryptedReply;
                        reply.createdAt = com.google.firebase.Timestamp.now();

                        FirestoreRefs.messages(chatId).add(reply);
                    } catch (Exception ex) {
                        Log.e("BotReply", "Failed to send bot reply", ex);
                    }
                });
            }, 4000);
        }
    }

    private void sendText() {
        String myUid = auth.getUid();
        if (myUid == null) {
            return;
        }
        String text = binding.etMessageInput.getText() != null ? binding.etMessageInput.getText().toString().trim() : "";
        if (text.isEmpty()) {
            return;
        }
        binding.etMessageInput.setText("");
        sendMessageInternal(myUid, text, null);
    }

    private void onImagePicked(@Nullable Uri uri) {
        if (uri == null) {
            return;
        }
        String myUid = auth.getUid();
        if (myUid == null) {
            return;
        }

        setInputEnabled(false);
        String fileName = System.currentTimeMillis() + "_" + myUid + ".jpg";
        StorageReference ref = FirebaseStorage.getInstance().getReference()
                .child("chat_images")
                .child(chatId)
                .child(fileName);

        ref.putFile(uri)
                .continueWithTask(task -> ref.getDownloadUrl())
                .addOnSuccessListener(downloadUri -> {
                    setInputEnabled(true);
                    sendMessageInternal(myUid, null, downloadUri.toString());
                })
                .addOnFailureListener(e -> {
                    setInputEnabled(true);
                    Toast.makeText(this, e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic), Toast.LENGTH_LONG).show();
                });
    }

    private void sendMessageInternal(String myUid, @Nullable String text, @Nullable String imageUrl) {
        if (sharedKey == null) {
            Toast.makeText(this, "E2EE keys not set up. Cannot send messages.", Toast.LENGTH_SHORT).show();
            return;
        }

        // Cancel typing status immediately when message is sent
        isCurrentlyTyping = false;
        typingHandler.removeCallbacks(typingTimeoutRunnable);
        setTypingStatus(false);

        DocumentReference messageRef = FirestoreRefs.messages(chatId).document();

        Map<String, Object> message = new HashMap<>();
        message.put("chatId", chatId);
        message.put("senderId", myUid);
        message.put("receiverId", peerUid);
        message.put("type", imageUrl != null ? "image" : "text");

        // Encrypt outgoing payload
        String encryptedText = "";
        String encryptedImageUrl = "";
        try {
            if (text != null && !text.isEmpty()) {
                encryptedText = E2EEncryptionManager.encrypt(text, sharedKey);
            }
            if (imageUrl != null && !imageUrl.isEmpty()) {
                encryptedImageUrl = E2EEncryptionManager.encrypt(imageUrl, sharedKey);
            }
        } catch (Exception e) {
            Log.e("ChatActivity", "Failed to encrypt outgoing payload", e);
            Toast.makeText(this, "Failed to encrypt message", Toast.LENGTH_SHORT).show();
            return;
        }

        message.put("text", encryptedText);
        message.put("imageUrl", encryptedImageUrl);
        message.put("createdAt", FieldValue.serverTimestamp());
        message.put("seenAt", null);

        Map<String, Object> chat = new HashMap<>();
        List<String> participants = new ArrayList<>();
        participants.add(myUid);
        participants.add(peerUid);
        chat.put("participants", participants);
        chat.put("lastUpdated", FieldValue.serverTimestamp());

        // Write generic text preview to chat index to prevent leak in metadata
        chat.put("lastMessage", imageUrl != null ? "🔒 Encrypted Image" : "🔒 Encrypted Message");

        WriteBatch batch = com.google.firebase.firestore.FirebaseFirestore.getInstance().batch();
        batch.set(messageRef, message);
        batch.set(FirestoreRefs.chat(chatId), chat, com.google.firebase.firestore.SetOptions.merge());
        batch.commit().addOnFailureListener(e -> Toast.makeText(this, e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic), Toast.LENGTH_LONG).show());
    }

    private void markSeenIfNeeded(List<com.google.firebase.firestore.DocumentSnapshot> docs) {
        String myUid = auth.getUid();
        if (myUid == null) {
            return;
        }

        WriteBatch batch = null;
        for (com.google.firebase.firestore.DocumentSnapshot doc : docs) {
            String receiverId = doc.getString("receiverId");
            if (receiverId == null || !receiverId.equals(myUid)) {
                continue;
            }
            if (doc.getTimestamp("seenAt") != null) {
                continue;
            }
            if (batch == null) {
                batch = com.google.firebase.firestore.FirebaseFirestore.getInstance().batch();
            }
            batch.update(doc.getReference(), "seenAt", FieldValue.serverTimestamp());
        }
        if (batch != null) {
            batch.commit();
        }
    }

    private void setInputEnabled(boolean enabled) {
        binding.btnPickImage.setEnabled(enabled);
        binding.btnSend.setEnabled(enabled);
        binding.etMessageInput.setEnabled(enabled);
        binding.bottomInputContainer.setAlpha(enabled ? 1f : 0.6f);
    }
}
