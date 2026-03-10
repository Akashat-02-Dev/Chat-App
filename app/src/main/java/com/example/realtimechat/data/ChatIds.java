package com.example.realtimechat.data;

public final class ChatIds {
    private ChatIds() {
    }

    public static String forUsers(String uidA, String uidB) {
        if (uidA == null || uidB == null) {
            throw new IllegalArgumentException("uidA and uidB must be non-null");
        }
        if (uidA.compareTo(uidB) < 0) {
            return uidA + "_" + uidB;
        }
        return uidB + "_" + uidA;
    }
}

