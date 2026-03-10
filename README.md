# RealTimeChat (Android • Java • Firebase)

Real-time 1:1 chat app with email/password auth, online/last-seen presence, image messages, and push notifications (Firebase Cloud Messaging).

## Features

- Email/Password authentication (Firebase Auth)
- Real-time messaging (Firestore snapshot listeners)
- Message seen status (`seenAt`)
- User presence (`online`, `lastSeen`)
- Image messages (Firebase Storage + Glide disk caching)
- Push notifications for new messages (Firestore trigger → Cloud Functions → FCM)

## Tech Stack

- Android: Java, ViewBinding, RecyclerView (ListAdapter + DiffUtil)
- Firebase: Auth, Firestore, Storage, Cloud Messaging
- Backend notifications: Firebase Cloud Functions (Node.js)

## Project Structure

- `app/` Android application
- `functions/` Firebase Cloud Functions (push notification sender)
- `firebase.json` Firebase CLI configuration

## Prerequisites

- Android Studio (includes JDK + Android SDK)
- A Firebase project
- Firebase CLI (for deploying Cloud Functions): https://firebase.google.com/docs/cli

## Firebase Setup

### 1) Create Firebase project + enable services

In Firebase Console:

- Authentication → Sign-in method → enable **Email/Password**
- Firestore Database → Create database
- Storage → Get started
- Cloud Messaging → available after adding the Android app

### 2) Add Android app to Firebase

- Firebase Console → Project settings → Your apps → Add app → **Android**
- Android package name:
  - `com.example.realtimechat`
- Download `google-services.json`
- Copy to:
  - `app/google-services.json`

### 3) Run the app

- Open the repo root in Android Studio
- Sync Gradle
- Run on a device/emulator

## Push Notifications (FCM) Setup

This project saves each user’s FCM token into Firestore at:

- `users/{uid}.fcmToken`

The Cloud Function `notifyNewMessage` runs on each new message document:

- `chats/{chatId}/messages/{messageId}`

It sends a push to the receiver’s device token when the receiver is offline.

### Deploy Cloud Functions

From the repo root:

```bash
firebase login
firebase use <your-firebase-project-id>
cd functions
npm install
cd ..
firebase deploy --only functions
```

### Test FCM quickly

- Install/run the app, sign in on a real device (recommended for notifications).
- Confirm `users/{uid}.fcmToken` is present in Firestore.
- Send a test push:
  - Firebase Console → Cloud Messaging → “Send test message” → paste the device token.

## Firestore Data Model

### Users

- `users/{uid}`
  - `uid`: string
  - `email`: string
  - `displayName`: string
  - `online`: boolean
  - `lastSeen`: timestamp
  - `fcmToken`: string

### Chats & Messages

- `chats/{chatId}`
  - `participants`: array of uid strings
  - `lastUpdated`: timestamp
  - `lastMessage`: string
- `chats/{chatId}/messages/{messageId}`
  - `senderId`: string
  - `receiverId`: string
  - `type`: `"text"` | `"image"`
  - `text`: string
  - `imageUrl`: string
  - `createdAt`: timestamp
  - `seenAt`: timestamp|null

## Build APK

### Debug APK

- Android Studio → Build → Build APK(s)
- Output:
  - `app/build/outputs/apk/debug/app-debug.apk`

### Release APK

- Android Studio → Build → Generate Signed Bundle / APK
- You need a keystore and signing config for release builds.

