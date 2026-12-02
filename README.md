Barta Chat
Barta Chat is an Android/Kotlin Multiplatform chat application built with Google AI Studio and connected to Firebase Authentication for phone number verification and user onboarding.
Firebase Configuration
Project Name: Default Gemini Project
Project ID: gen-lang-client-0688964635
App ID: 1:290662945664:android:f1105dae6089b863916765
Package Name: com.aistudio.bartachat.kmpwn
Authentication Providers: Phone (Enabled), Google (Enabled)
Phone Authentication & OTP Setup
1. Enable Phone Sign-In:
Open Firebase Console -> Authentication -> Sign-in method -> enable Phone.
2. Configure SMS Region Policy:
Go to Authentication -> Settings -> SMS region policy and allow Bangladesh (+880) (or target regions).
3. Add SHA Fingerprints & google-services.json:
Add your SHA-1 and SHA-256 fingerprints under Project Settings -> General -> Your apps.
Download the latest google-services.json file and place it in your Android app module (app/).
4. Testing Without Live SMS:
In Authentication -> Sign-in method -> Phone (Edit), add a test phone number (e.g., +8801737127594) and a 6-digit verification code (e.g., 123456).
5. Production SMS (Blaze Plan):
Live SMS OTP delivery to real user devices requires upgrading the Firebase project from the Spark plan to the Blaze (Pay-as-you-go) billing plan.
Recent Updates
Updated phone authentication error handling to display raw Firebase error codes and messages ([errorCode]: message) instead of a hardcoded provider-disabled message, while logging error details for debugging.
Ensured clean E.164 phone number formatting (such as +8801737127594).
Verified the end-to-end flow from phone verification to the Complete your profile screen.
Troubleshooting
[ERROR_OPERATION_NOT_ALLOWED]: Confirm that the Phone provider is enabled, Bangladesh (+880) is allowed under SMS region policy, and the app is pointing to Project ID gen-lang-client-0688964635.
Low Memory During File Uploads: Close background apps/tabs or pass the Project ID, App ID, and package name directly in your AI Studio prompt if uploading google-services.json in a mobile browser fails.
