package com.example.realtimechat.data;

import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

public final class FirestoreRefs {
    private FirestoreRefs() {
    }

    public static CollectionReference users() {
        return FirebaseFirestore.getInstance().collection("users");
    }

    public static DocumentReference user(String uid) {
        return users().document(uid);
    }

    public static CollectionReference chats() {
        return FirebaseFirestore.getInstance().collection("chats");
    }

    public static DocumentReference chat(String chatId) {
        return chats().document(chatId);
    }

    public static CollectionReference messages(String chatId) {
        return chat(chatId).collection("messages");
    }
}

