# Pixel Keys — Android keyboard (beta)
Independent Android InputMethodService for tablets and phones. Original Material-inspired design, Russian/English layouts, numeric row, symbols, emoji, split layout on wide screens, cursor movement and explicit editor clipboard actions.

Install the APK, open Pixel Keys, enable it in Android input settings, select it, then use the test field. For voice, explicitly grant microphone permission. The keyboard prefers Android's on-device SpeechRecognizer (API 31+, installed language model required). If it is unavailable, the user can explicitly allow system online speech recognition in settings. The system speech provider may transmit audio; the keyboard itself has no INTERNET permission. Voice is disabled in password and no-personalized-learning fields and cancelled when focus changes. No stored text, clipboard history or analytics.

This beta does not include Gboard's predictive language model, swipe typing or floating keyboard. Build and UI tests do not establish that the speech provider or language packs on a particular tablet work. Android APIs used: InputMethodService, InputConnection, SpeechRecognizer. No Google proprietary keyboard code.

Build: JDK 17, Android SDK 35, Gradle 8.9, AGP 8.7.3. See the dedicated GitHub Actions workflow on the pixel-keys branch. Pixel Shield VPN's main branch is unchanged.
