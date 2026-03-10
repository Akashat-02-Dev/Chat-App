package com.example.realtimechat.ui;

import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.realtimechat.R;
import com.example.realtimechat.data.ChatIds;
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

public final class ChatActivity extends AppCompatActivity {
    public static final String EXTRA_PEER_UID = "peer_uid";
    public static final String EXTRA_PEER_NAME = "peer_name";

    private ActivityChatBinding binding;
    private FirebaseAuth auth;
    private ListenerRegistration messagesRegistration;
    private ListenerRegistration peerRegistration;
    private MessageAdapter adapter;
    private ActivityResultLauncher<String> pickImageLauncher;

    private String peerUid;
    private String peerName;
    private String chatId;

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
        chatId = ChatIds.forUsers(myUid, peerUid);

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(peerName != null ? peerName : "");
        }
        binding.toolbar.setNavigationIcon(android.R.drawable.ic_menu_close_clear_cancel);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        subscribePeerStatus();
        adapter = new MessageAdapter(myUid);
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        binding.messages.setLayoutManager(layoutManager);
        binding.messages.setHasFixedSize(true);
        binding.messages.setItemViewCacheSize(80);
        binding.messages.setAdapter(adapter);

        pickImageLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(), this::onImagePicked);

        binding.send.setOnClickListener(v -> sendText());
        binding.pickImage.setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        subscribeMessages();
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

            if (Boolean.TRUE.equals(profile.online)) {
                binding.toolbar.setSubtitle(getString(R.string.online));
            } else if (profile.lastSeen != null) {
                java.util.Date date = profile.lastSeen.toDate();
                String formatted = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(date);
                binding.toolbar.setSubtitle(getString(R.string.last_seen, formatted));
            } else {
                binding.toolbar.setSubtitle(getString(R.string.offline));
            }
        });
    }

    private void subscribeMessages() {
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
                messages.add(m);
            });
            adapter.submitList(messages, () -> binding.messages.scrollToPosition(Math.max(0, messages.size() - 1)));
            markSeenIfNeeded(snap.getDocuments());
        });
    }

    private void sendText() {
        String myUid = auth.getUid();
        if (myUid == null) {
            return;
        }
        String text = binding.message.getText() != null ? binding.message.getText().toString().trim() : "";
        if (text.isEmpty()) {
            return;
        }
        binding.message.setText("");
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
        DocumentReference messageRef = FirestoreRefs.messages(chatId).document();

        Map<String, Object> message = new HashMap<>();
        message.put("chatId", chatId);
        message.put("senderId", myUid);
        message.put("receiverId", peerUid);
        message.put("type", imageUrl != null ? "image" : "text");
        message.put("text", text != null ? text : "");
        message.put("imageUrl", imageUrl != null ? imageUrl : "");
        message.put("createdAt", FieldValue.serverTimestamp());
        message.put("seenAt", null);

        Map<String, Object> chat = new HashMap<>();
        List<String> participants = new ArrayList<>();
        participants.add(myUid);
        participants.add(peerUid);
        chat.put("participants", participants);
        chat.put("lastUpdated", FieldValue.serverTimestamp());
        chat.put("lastMessage", imageUrl != null ? "Image" : (text != null ? text : ""));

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
        binding.pickImage.setEnabled(enabled);
        binding.send.setEnabled(enabled);
        binding.message.setEnabled(enabled);
        binding.inputContainer.setAlpha(enabled ? 1f : 0.6f);
    }
}
