const admin = require("firebase-admin");
const functions = require("firebase-functions");

admin.initializeApp();

exports.notifyNewMessage = functions.firestore
  .document("chats/{chatId}/messages/{messageId}")
  .onCreate(async (snap, context) => {
    const message = snap.data() || {};
    const receiverId = message.receiverId;
    const senderId = message.senderId;

    if (!receiverId || !senderId) {
      return null;
    }

    const receiverRef = admin.firestore().collection("users").doc(receiverId);
    const receiverDoc = await receiverRef.get();
    if (!receiverDoc.exists) {
      return null;
    }

    const receiver = receiverDoc.data() || {};
    const token = receiver.fcmToken;
    const receiverOnline = receiver.online === true;

    if (!token || receiverOnline) {
      return null;
    }

    const senderDoc = await admin.firestore().collection("users").doc(senderId).get();
    const sender = senderDoc.exists ? senderDoc.data() || {} : {};
    const senderName = sender.displayName || sender.phoneNumber || "New message";

    const type = message.type;
    const text = (message.text || "").toString();
    const body = type === "image" ? "Image" : text || "New message";

    const payload = {
      token,
      notification: {
        title: senderName,
        body
      },
      data: {
        chatId: context.params.chatId,
        messageId: context.params.messageId,
        senderId,
        receiverId,
        type: type || "text"
      },
      android: {
        priority: "high"
      }
    };

    try {
      return await admin.messaging().send(payload);
    } catch (err) {
      const code = err && err.errorInfo && err.errorInfo.code ? err.errorInfo.code : "";
      if (code === "messaging/registration-token-not-registered") {
        await receiverRef.set({ fcmToken: null }, { merge: true });
      }
      throw err;
    }
  });

