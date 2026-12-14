# Mise for Mealie — Native Android App

Native Kotlin + Jetpack Compose + Material 3 companion app for your self-hosted Mealie fork.

## Features Included in Scaffold
- **Mise Ceramic (Light) & Obsidian (Dark) Material 3 Theme** with Signal Persimmon (`#E85D04` / `#FF7A2F`) accents
- **5-Tab Bottom Navigation**: Home, Recipes, Plan, Lists, More
- **Mealie REST API Client** (`MealieApiService`) wired to `/api/recipes`, `/api/households/pantry/statuses`, `/api/households/self/want-to-try`, `/api/households/mealplans/{id}/cooked`, `/api/households/shopping/items`, and `/api/ai/chat`
- **Pantry barcode lookup** in **More → Pantry → Scan Barcode**. Connect Open Food Facts in Mealie Site Settings first. Camera scanning uses Google Play services. You can also type the barcode.
- **Offline-First Room Database** (`MiseDatabase`) for cached recipes and instant grocery check-offs
- **Android Share Sheet (`ACTION_SEND`)** intent filter for 1-tap recipe URL imports from Chrome, Instagram, or TikTok
- **Jetpack Glance Home Screen Widget** (`TonightDinnerWidget`) for tonight's dinner

## Build Instructions
1. Open `android/` in **Android Studio Ladybug (2024.2+)** with JDK 17.
2. Let Gradle sync dependencies.
3. Run the `app` configuration on a device or emulator (`minSdk 26`, `targetSdk 35`).
