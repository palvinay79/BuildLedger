# BuildLedger Privacy Policy

**Last Updated:** December 2026
**Application:** BuildLedger (`com.aistudio.buildledger.vkrtxq`)

BuildLedger respects your privacy and is committed to protecting your personal and construction business data. This Privacy Policy explains what information BuildLedger collects, how it is used, how advertisements and consent work, and what choices you have.

---

## 1. Information You Provide & How We Store It

- **Account Information:** When you create or sign in to an Email/Password account via **Firebase Authentication**, we process your name, email address, user ID (UID), and optional profile details (phone number and country code) to authenticate your account, verify your email, and sync your records across devices.
- **Construction Records:** Your projects, expenses, materials, inventory, workers, attendance logs, custom currencies, reminders, and generated PDF statements are stored locally on your device (Room database) for offline access and synced to your private account space in **Google Cloud Firestore** (`/users/{uid}/...`).
- **Optional Receipt Scanning:** If you choose to scan a receipt photo, the selected image is processed to extract expense line items only when you initiate a scan.

We do **not** sell your construction project records, client details, or financial ledgers to third parties.

---

## 2. Advertising (Google AdMob)

BuildLedger displays unobtrusive advertisements (Banner Ads, Native Ads, and frequency-capped Interstitial Ads at natural transitions) powered by **Google AdMob** (`com.google.android.gms:play-services-ads`) to support ongoing app development.

Depending on your region and consent choices, Google AdMob and its certified ad technology partners may collect and process:
- **Advertising ID** (Android `AD_ID`) and device/app identifiers
- **Coarse location** (inferred from IP address)
- **App interactions and ad diagnostics** (ad views, taps, crash/performance metrics, and fraud prevention signals)

Ads are never shown inside active financial forms, expense entry, or calculations, and BuildLedger does not share your private Firestore project or expense records with advertisers.

For more information on how Google uses data in advertising, visit [Google Privacy & Terms – Advertising](https://policies.google.com/technologies/ads).

---

## 3. Consent Management (Google User Messaging Platform – UMP)

BuildLedger integrates **Google's User Messaging Platform (UMP) SDK** to comply with global privacy laws, including the **EU/UK/Swiss GDPR**, **ePrivacy Directive**, and applicable **US state privacy regulations**.

- Where required by law, BuildLedger displays a consent message before requesting personalized ads.
- If you decline ad personalization or live in a region where consent is required and not granted, Google AdMob serves only non-personalized or limited ads (or hides ads completely when ad requests are not permitted).
- You can review or update your ad consent choices at any time via **Account Settings → Ad Privacy Options** (shown wherever privacy options are required) or by resetting/deleting your Android Advertising ID in your device's Android Settings (**Settings → Google → Ads**).

---

## 4. Data Security

All data transmitted between BuildLedger, Firebase Authentication, Cloud Firestore, and Google AdMob is encrypted in transit using HTTPS/TLS. Your Firestore records are isolated under your authenticated Firebase UID and protected by server-side Firestore Security Rules.

---

## 5. Data Retention & Account Deletion

Your project and account data remain stored while your account is active. You may delete individual projects, expenses, materials, workers, or reminders directly inside the app at any time.

To permanently delete your entire BuildLedger account and all associated cloud and device data directly inside the app:
1. Open **BuildLedger** and tap your profile avatar to open **Account Settings**.
2. Tap **Delete Account** and confirm with your account password.
3. BuildLedger immediately deletes your Firebase Authentication account, all cloud records stored under `/users/{uid}` in Cloud Firestore (projects, expenses, materials, workers, attendance, payments, custom categories, custom currencies, reminders, notifications, and settings), and all locally cached records on your device.

If you no longer have access to the app, you may also request full account and data deletion by contacting the developer email listed on the Google Play Store listing.

---

## 6. Children's Privacy

BuildLedger is a construction project and expense management tool intended for general/business audiences and is not directed to children under the age of 13 (or the equivalent minimum age in your jurisdiction).

---

## 7. Changes to This Privacy Policy

We may update this Privacy Policy as BuildLedger evolves or legal requirements change. Updates will be reflected by the "Last Updated" date above and within the in-app Privacy Policy screen.
