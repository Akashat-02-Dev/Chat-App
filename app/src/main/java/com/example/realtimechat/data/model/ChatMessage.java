package com.example.realtimechat.data.model;

import com.google.firebase.Timestamp;

public final class ChatMessage {
    public String id;
    public String chatId;
    public String senderId;
    public String receiverId;
    public String type;
    public String text;
    public String imageUrl;
    public Timestamp createdAt;
    public Timestamp seenAt;

    public ChatMessage() {
    }
}

