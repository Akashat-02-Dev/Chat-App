package com.example.realtimechat.data.model;

import com.google.firebase.Timestamp;

public final class UserProfile {
    public String uid;
    public String phoneNumber;
    public String displayName;
    public Boolean online;
    public Timestamp lastSeen;
    public String fcmToken;
    public String publicKey;
    public String profileImageUrl;

    public UserProfile() {
    }
}

