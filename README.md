# RealTimeChat (E2EE • Material 3 • Android • Firebase)

A highly secure, enterprise-grade, real-time 1:1 chat application featuring client-side **End-to-End Encryption (E2EE)**, **Firebase Phone Authentication (OTP)**, and a **Material 3 / Apple Glassmorphic design system** with DayNight light/dark theme support.

---

## 🛠️ Technology Stack & Languages

- **Android Client:** Native Java (Java 17 compatibility, Android SDK 34)
- **UI Architecture:** Material Components (Material 3), ViewBinding, RecyclerView with ListAdapter + DiffUtil for flicker-free real-time updates.
- **Security/Cryptography:** Native Java Cryptography Architecture (JCA), ECDH Curve `secp256r1`, AES-GCM-128, SHA-256 Key Derivation.
- **Backend/Cloud Infrastructure:** 
  - Firebase Authentication (Phone OTP)
  - Firebase Firestore (Real-time listeners & metadata)
  - Firebase Cloud Storage (Secure media hosting)
  - Firebase Cloud Functions (Node.js backend triggers for push notifications)
  - Firebase Cloud Messaging (FCM) for low-latency notifications

---

## 📐 Architecture

The codebase adheres to clean separation of concerns and robust client-side encryption flows:

```
┌─────────────────────────────────────────────────────────────────────────┐
│                           PRESENTATION LAYER                            │
│   MainActivity (List/Sync)  ◄───►  ChatActivity (E2EE Message Exchange)   │
│   [ViewBinding]                    [Apple Glassmorphism UI & M3 Theme]  │
└────────────────────────────────────┬────────────────────────────────────┘
                                     │ (Data Streams)
                                     ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                               DATA LAYER                                │
│   UserProfile (Schema Model) ◄──►  E2EEncryptionManager (ECDH/AES-GCM)   │
│   FirestoreRefs (DB Paths)   ◄──►  EncryptedSharedPreferences (Key Cache)│
└────────────────────────────────────┬────────────────────────────────────┘
                                     │ (Network Requests)
                                     ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                             INFRASTRUCTURE                              │
│   Firebase Auth (Phone OTP)  ◄──►  Firebase Firestore (Encrypted Docs)   │
│   Firebase Storage (Assets)  ◄──►  Cloud Functions & FCM (Node.js/Push) │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## 🔒 Security & Firewall Features

### 1. End-to-End Encryption (E2EE)
Messages and image attachments are encrypted on the sender's device and decrypted only on the recipient's device. No plaintext messages or media URLs are ever transmitted or stored on Firebase servers.

#### Cryptographic Key Handshake (ECDH)
The cryptographic handshake relies on Elliptic Curve Diffie-Hellman (ECDH) key agreement:

```mermaid
sequenceDiagram
    autonumber
    actor Alice as Alice (User A)
    actor Bob as Bob (User B)
    participant FS as Firestore DB

    Note over Alice, Bob: Local Keypair Generation (ECDH secp256r1)
    Alice->>Alice: Gen EC Keypair (PrivA, PubA)
    Bob->>Bob: Gen EC Keypair (PrivB, PubB)

    Note over Alice, FS: Public Key Exchange
    Alice->>FS: Upload PubA to /users/uidA
    Bob->>FS: Upload PubB to /users/uidB

    Note over Alice, Bob: Dynamic Key Agreement & Session Key Derivation
    Alice->>FS: Fetch PubB
    Bob->>FS: Fetch PubA
    Alice->>Alice: Compute ECDH(PrivA, PubB) & Hash (SHA-256) -> SessionKey
    Bob->>Bob: Compute ECDH(PrivB, PubA) & Hash (SHA-256) -> SessionKey

    Note over Alice, Bob: Encrypted Communication (AES-GCM-128)
    Alice->>Alice: Encrypt message text & URL with SessionKey (GCM + IV)
    Alice->>FS: Upload encrypted payload
    FS->>Bob: Sync encrypted payload (Real-time listener)
    Bob->>Bob: Decrypt payload using SessionKey
```

---

### 2. Firestore Security Rules Firewall
The database is protected by a strict, participant-aware access control firewall defined in `firestore.rules`. Access is strictly limited to authenticated participants of each respective conversation room.

```mermaid
graph TD
    User["Client App / User"] -->|"Requests Action"| FW["Firestore Security Rules Firewall"]
    
    FW -->|"Read/Write user profile"| RuleUsers{"request.auth != null?"}
    RuleUsers -->|"Yes"| MatchUid{"request.auth.uid == targetUid?"}
    MatchUid -->|"Yes"| AllowWrite["Allow Write/Edit Profile"]
    RuleUsers -->|"Yes (Get/Search)"| AllowReadUsers["Allow Read Profiles"]
    
    FW -->|"Read/Write Chat or Messages"| RuleChats{"request.auth != null?"}
    RuleChats -->|"Yes"| ParseChatId{"Is request.auth.uid part of chatId.split('_')?"}
    ParseChatId -->|"Yes"| AllowChat["Allow Access to Chat & Sub-Messages"]
    ParseChatId -->|"No"| DenyChat["Block Access - Missing Permissions"]
```

---

## 📱 Features

- **Phone OTP Authentication:** Free whitelisting supports rapid, billing-free sandbox testing.
- **Direct Chat by Phone:** Tap the `+` FAB to lookup and chat with any registered phone number instantly.
- **Suffix Phone Contacts Sync:** Auto-syncs contacts using dynamic formatting-agnostic (last-10-digit) matching.
- **Dynamic DayNight Styling:** Auto-adapts bubble backgrounds, card outlines, and text colors to system Light/Dark settings.
- **Interactive E2EE Tester Bot:** Built-in bot (`+1 555-010-0002`) simulates E2E secure keys agreement, typing indicators, and read receipts locally.

---

## 🚀 Setup & Deployment

### 1) Firestore Rules Deployment
Upload the secure firewall rules from the repository root:
```bash
firebase deploy --only firestore
```

### 2) Deploy Cloud Functions (Notifications)
```bash
cd functions
npm install
cd ..
firebase deploy --only functions
```

### 3) Build APK
Compile and package the themed debug build:
```bash
.\gradlew.bat assembleDebug
```
Output directory: `app/build/outputs/apk/debug/app-debug.apk`
