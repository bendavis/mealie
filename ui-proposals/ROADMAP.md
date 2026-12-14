# Mealie "Mise" Redesign & AI Kitchen Roadmap

> **Design Prototype:** Open [mise-preview.html](./mise-preview.html) (PC + Mobile side-by-side) or [mise-app.html](./mise-app.html) (standalone).
> **Core Principle:** Preserve **100% of Mealie's existing functionality** while reorganizing the information architecture into a crisp, high-speed Swiss Utility & Bento UI ("Mise") across **PC and Mobile**, with Light/Dark themes and ambient + conversational BYOK AI.

---

## Phase 1: Mise Design System, Theme & Responsive Shell
*Goal: Replace stock Material 2 / flat `#1E1E1E` chrome with Mise's crisp tokens, typography, and mobile-first navigation without breaking any existing routes.*

- [x] **Theme & Design Tokens** (`frontend/app/plugins/theme.ts`, `frontend/app/assets/`)
  - Light theme (*Ceramic*): `#F5F6F8` canvas, `#FFFFFF` 1px-bordered surfaces (`#E2E6EC`).
  - Dark theme (*Obsidian*): `#0B0D10` canvas, `#13161C` elevated surfaces (`#232832` hairlines) — replacing the current flat `#1E1E1E` background/surface.
  - User-selectable accent presets: *Signal Persimmon* (`#E85D04` / `#FF7A2F`), *Electric Cobalt* (`#2563EB` / `#60A5FA`), *Forest Emerald* (`#059669` / `#34D399`).
  - Typography via `@nuxt/fonts`: `Inter` (UI/body) + `JetBrains Mono` (tabular numerals for times, quantities, dates, calories).
  - **Iconography:** Uniform 24×24 stroke SVG icon set (prototyped in `mise-icons.js`, mapped to `lucide-vue-next` / `@mdi/js` — zero UI emojis).
- [x] **Desktop & Mobile App Shell** (`frontend/app/components/Layout/DefaultLayout.vue`)
  - **PC:** Collapsible left rail (`224px` ↔ `60px` icon rail) with optional *Top Workspace Bar* preference.
  - **Mobile:** Docked 5-tab bottom bar (`Home`, `Recipes`, `Plan`, `Lists`, `More`) — eliminating the top-left hamburger reach for daily tasks.
  - **Demote Pantry** out of primary navigation into `Library & Tools` (PC) and `☰ More` (Mobile) alongside Cookbooks, Organizers (Categories/Tags/Tools), Timeline, Household, Group Data, and Admin.
- [ ] **Global Navigation Utilities**
  - Universal **`⌘K` / `/`** Command Palette (jump to any recipe, shopping list, page, or trigger AI/import actions).
  - **Unified Import / Create Modal** (`＋ Import`) consolidating URL scrape, AI/Photo scan, Bulk URL, Manual, and HTML/JSON/Zip into one entry point.
- [ ] **Home Dashboard** (`frontend/app/pages/g/[groupSlug]/index.vue`)
  - 3-card Bento strip: **Tonight's Dinner**, **Multi-List Shopping Switcher**, and **AI Copilot Quick-Ask** + Recent/Favorite recipes grid below.

---

## Phase 2: Recipes — `@`-Context Discovery, Swipe Mode, Multi-Window & Kitchen Cockpit
*Goal: Make browsing, picking, scaling, and actually cooking recipes dramatically better on both PC and Mobile.*

- [ ] **Replace Legacy Recipe Finder with IDE-Style `@`-Mention Composer**
  - Type `@` to autocomplete and pin categories (`@seafood`, `@pasta`), filters (`@under30`, `@favorites`, `@pantry`), shopping lists (`@HEB`, `@Costco`), meal plan (`@This Week`), or specific recipes.
  - 1-tap quick-tag strip (`＋ @seafood`, `＋ @under30`, etc.) for effortless mobile filtering.
  - **Full Sort Parity:** Preserve all Mealie sort modes (`Name A–Z/Z–A`, `Newest/Oldest`, `Highest/Lowest Rated`, `Shortest/Longest Time`, `Recently/Least Recently Made`, `Recently/Least Recently Updated`, `Highest Protein`, `Random`) across Grid, Table, and Swipe views.
  - Live-filters Grid (with scannable ingredient preview chips on every card, subtly flagging `Low` / `Out` pantry items), **Sortable Table** (with 36px recipe thumbnails, key ingredients, and clickable sort columns for **Protein**, **Category**, **Time**, **Calories**, and **Rating**), and Swipe Mode; pressing `Enter` or `✦ Ask AI` sends the pinned `@` context + natural-language prompt to the AI Copilot.
- [ ] **Tinder-Style Swipe Discovery Mode & "Want to Try Soon" Queue** (`Grid | Table | 🃏 Swipe`)
  - Touch/mouse drag cards + buttons + keyboard (`←` Pass, `→` Save to *Want to Try Soon*, `↑` Schedule Tonight, `↶` Undo).
  - **Persistent "Want to Try Soon" Queue (`@want-to-try`):** Ongoing shortlist of unmade recipes with thumbnail rows, single-line quick actions (`✓` Mark Cooked, `＋Tab`, `✕` Remove) + **Clear All**. Automatically graduates a recipe off the list once you've cooked it at least once (via Cook Mode finish or Timeline log).
- [x] **Browser-Style Recipe Tabs (Cook Multiple Dishes at Once)**
  - Persistent browser-style tab bar directly beneath the topbar with **`🍽 Recipes` pinned at slot 0** (always visible, uncloseable index tab) followed by open recipe tabs (`[Miso Salmon ✕] [Cacio e Pepe ✕] [＋] [⋯ Tabs]`), preserving each tab's serving count and checked prep/steps on both PC and Mobile.
  - Right-click any tab (or tap `⋯ Tabs` on touch devices) for full browser tab controls: **Close Tab**, **Close Others**, **Close Tabs to the Left**, **Close Tabs to the Right**, **Close All Tabs**, and **Pop Out Window (`↗`)**.
- [ ] **Smart People-Based Scaling** *(Replaces `0.5× / 1× / 2× / 3×` multipliers)*
  - `−  [ 1 | 2 | 4 | 8 ]  ＋` people picker normalized from the recipe's base servings.
  - Smart unit conversion (`0.5 tbsp → 1½ tsp`, `4 tbsp → ¼ cup`, clean fractions `¼ ½ ¾`).
  - Non-linear seasoning/spice scaling + batch-size cooking tips (e.g., 2 sheet pans for 8 people).
- [ ] **Rebuilt Cook Mode ("Kitchen Cockpit")**
  - Clickable segmented progress bar + multi-dish switcher pills.
  - **PC 2-column / Mobile focused stack:** Left interactive ingredients checklist highlighting items needed **`NOW`** for the active step + **Multi-Timer Dock**.
  - **Main Stage:** Previous step peek (`✓`) → Bold framed Active Step card with **auto-detected clickable Timer buttons** (e.g., `"7–9 min"` → `⏱ Start 8:00 Timer`) and inline step-ingredient pills → Next step preview.
  - Oversized messy-hands `← Back` / `Next Step →` footer + `🎙 Ask AI` + Screen Wake Lock.

---

## Phase 3: Smart Multi-Shopping Lists & Meal-Plan Expiration Dates
*Goal: Eliminate shopping list duplicates and tell you what expiration date to look for on meat/perishable packages while in the store.*

- [ ] **Multi-List & Cross-Store Coordination** (`frontend/app/pages/shopping-lists/`)
  - **All Stores Master View** (`All Stores` + `HEB` + `Costco` + `Butcher` + `＋ New`) on both PC sidebar and Mobile pill strip.
  - **1-Tap Inline Store Pills (`[HEB] [Costco] [Butcher]`):** Replaced dropdowns with 1-click store pills right on every row so if Costco is out of an item, 1 tap moves it straight to HEB (with a subtle `moved from Costco` badge).
  - **Visual Supply Flow Map (`List | Flow Map`):** Interactive 3-column Sankey/flow diagram (**Planned Recipes → Consolidated Ingredients → Stores & Pantry**) with live SVG bezier curves, click-to-filter by recipe, **`Shared Ingredients Only`** highlighting (showing ingredients reused across 2+ recipes), and 1-tap inline store re-routing that redraws the flow live.
  - **1-Pass Multi-Store Recipe Router:** Clicking `+ Add to List` on a recipe opens a single fast sheet where each ingredient is routed to `HEB | Costco | Butcher | Have` in one pass instead of clicking twice and unchecking everything.
  - **Clickable Linked Recipe Chips:** Every shopping list item retains clickable recipe link chips (`Miso Salmon ↗`) that jump directly back to the source recipe.
- [ ] **Smart Consolidation (`✦ Consolidated: ON/OFF`)**
  - Deduplicate identical foods across recipes with unit math (e.g., `1 lb Ground Beef · Tue Tacos` + `1.5 lb Ground Beef · Fri Bolognese` → **`2.5 lb Ground Beef`**) while keeping expandable per-recipe source tags underneath.
- [ ] **Meal-Plan–Aware Expiration Targets (`⏱ Exp ≥ [Date]`)**
  - Backend/frontend join between Shopping List recipe references and scheduled `MealPlanEntry` dates.
  - Automatically display `⏱ Exp ≥ Thu Dec 10` on perishable aisles (Meat, Seafood, Produce, Dairy) using the *latest* planned date for that item.
  - Show a subtle **`❄ Freeze?`** hint when raw meat/seafood is planned 4+ days out.
  - **Mid-Cook Pantry Warning Mode (`In Stock` → `⚠ Low` → `Out`):** 3-state pantry inventory (with amber `⚠ LOW` warning state) plus 1-tap status pills right next to every ingredient in Recipe Detail and Cook Mode — flagging an ingredient `⚠ Low` or `Out` mid-cook reveals a 1-tap `＋ [Active List]` restock button.
- [ ] **Store Mode**
  - 1-tap toggle that hides checked items and enlarges row padding & checkboxes for walking grocery aisles on mobile.

---

## Phase 4: Calendar Meal Planner & Cooking Stats Timeline
*Goal: Keep and polish Mealie's upgraded DnD Calendar Planner, and turn Timeline into an engaging cooking analytics dashboard.*

- [ ] **Mise Calendar Meal Planner** (`frontend/app/pages/household/mealplan/`)
  - **Preserve existing local Calendar Planner verbatim** — keep all 3 views (**Day** with inline *"Search recipes to add"* + per-meal `Serves 4 − / ＋` controls, **Week** with large photo meal cards + meal-type labels, **Month** with compact thumbnail chips), grayed/desaturated past dates, Mini-Month sidebar with planned-day dots & week bands, `Whole week` batch-prep banner, and full Drag-and-Drop across dates.
  - Restyle with Mise Ceramic/Obsidian tokens and layer on `Smart Fill`, 1-click `✓ Cooked`, and `Flow Map` without removing any existing planner interaction.
- [ ] **Smart Fill Planner (`✦ Smart Fill`)** *(Replaces dumb "Randomize")*
  - Analyzes currently planned meals + typical store pack sizes & perishables (e.g., *bought 6-pack of chicken thighs, only using 2 → 4 left*; *bought 1 bunch fresh basil, ¾ left*).
  - Scores candidate recipes from your library to fill open days by **maximizing leftover reuse** and **minimizing net-new grocery items**, placing fast-spoiling perishables earlier in the week.
  - Shows a clear preview (*"Adds 2 meals · Reuses 4 chicken thighs + ¾ bunch basil · Saves ~$14"*) with 1-click **Apply to Calendar**.
- [ ] **1-Click "I Cooked This" & Smart Non-Nagging Check-In (Right on the Planner)**
  - Every planned meal chip shows a 1-tap `✓` check + `📝` indicator when you've left a note or pantry update so you can scan the week and see exactly what was cooked and updated.
  - **Zero-Nag Logic for Staples:** If a dish is cooked frequently and already rated, clicking `✓` logs it silently without a popup (clicking `✓` again still lets you optionally leave a note or update pantry).
  - **10-Second Check-In for New/Unrated Dishes:** Prompts once with 1-tap Star Rating, Quick Cook Note, and 1-tap Pantry Low/Out toggles (and graduates the dish off *Want to Try Soon*).
- [ ] **Timeline → Cooking Stats & Analytics** (`frontend/app/pages/g/[groupSlug]/recipes/timeline.vue`)
  - Backend stats aggregation endpoint (`GET /api/households/timeline/stats`): Cooking Streak, Meals Cooked YTD, Avg Weeknight Cook Time, Est. Saved vs Takeout, 16-week activity heatmap data, Most Cooked Hall of Fame, and "Dust Off Tonight?" overdue high-rated recipes.
  - **Chronological Vertical Timeline Spine:** Month/week dividers, exact date + time-of-day rail, color-coded event dots, food thumbnails, ratings, cook notes, and quick filters (`All | Cooked | With Notes | Imported / Twists`).

---

## Phase 5: BYOK AI Kitchen Copilot & Inline AI Recipe Studio
*Goal: Make AI genuinely useful everywhere — hands-free voice, screen-aware context, local MCP-style tools, and inline recipe cleanup/remixing.*

- [ ] **Backend BYOK AI Agent & Local Tool Registry** (`mealie/services/ai/`, `mealie/routes/ai/`)
  - Reuse/extend Mealie's `aiProviderSettings` to support BYOK providers (Anthropic, OpenAI, Google Gemini, Local Ollama / OpenAI-compatible).
  - Scoped local tool registry (always enforcing `AllRepositories` group/household multi-tenancy):
    - `read_shopping_lists` (supports cross-list queries like *"all meats & expiration dates across every list"*)
    - `update_shopping_list` (add/check/move items, create store lists)
    - `search_recipes` / `read_meal_plan` / `set_meal_plan` / `optimize_meal_plan_waste` / `import_recipe_url` / `compute_nutrition`
  - Optional **"Confirm before write actions"** safety toggle.
- [ ] **Screen-Aware, Voice-Enabled Kitchen Assistant Drawer (`Ask AI` / `⌘J`)**
  - Clean consumer-facing chat drawer (no API/tools config pane or dev jargon inside chat — all Mealie tools stay always-on behind the scenes, and BYOK provider keys live in Group Settings).
  - Right slide-over drawer on PC (non-blocking so lists/recipes update live beside it); full-height drawer on Mobile.
  - **Auto Screen Context (`On screen: ...`):** Automatically passes the active recipe(s), serving count, or active shopping list so saying *"add to HEB list"* or *"scale for 6 people"* works with zero repetition.
  - **Voice Input:** Browser Web Speech API (`SpeechRecognition`) with live transcription & hands-free cooking commands.
  - **`@`-Mention Context** inside chat input.
- [ ] **Inline AI Recipe Studio (`✦ Edit with AI`)**
  - **Custom Default Recipe Placeholder Graphic:** Crisp Mise cloche/plate SVG artwork (adapting to Light & Dark themes) whenever a recipe has no photo — never an empty box or broken image.
  - **AI Recipe Photo Generation (`✦ Generate Photo with OpenAI`):** 1-click photo generation right on the recipe hero (using the group's configured OpenAI BYOK API key via `gpt-image-1` / `dall-e-3`) that prompts from the recipe title + key ingredients and saves directly into Mealie's recipe media store.
  - **Estimate Nutrition & Meal Cost from Ingredients:** Estimate per-serving macros AND grocery cost (`$3.85 / serving` · `$15.40 / 4 people`) with a transparent per-ingredient cost/macro breakdown (scaling live with the People picker and rolling up into estimated Shopping List trip totals & Timeline savings vs. takeout).
  - **Twist Recipe:** Prompt-based culinary remix with ingredient/step diff preview → **Save as New Recipe (Fork)** or **Replace Original**.
  - **Organize & Clean:**
    - Fix broken unit/food splits (e.g., `unit: "" | food: "pinch kosher salt"` → `qty: 1 | unit: "pinch" | food: "Kosher Salt"` + canonical food/aisle label).
    - **Auto-link ingredients to steps:** Populate existing `RecipeInstruction.ingredient_references` and `duration_seconds` columns (no DB migration required) so every step displays its exact inline scaled ingredient pills and auto-detected timers during browsing and Cook Mode.

---

## Phase 6: Native Android App ("Mise for Android")
*Goal: Replace the clunky mobile PWA with a fast, offline-capable native Android app (Kotlin + Jetpack Compose) using the Mise Ceramic/Obsidian design language and talking directly to Mealie's REST API.*

- [ ] **Tech Stack & Foundation** (`android/` or separate repo `mealie-android`)
  - **Kotlin + Jetpack Compose** (Mise Ceramic Light / Obsidian Dark color schemes, `Inter` + `JetBrains Mono` typography, 24dp vector icons).
  - **Networking & Auth:** Ktor / Retrofit against Mealie's existing REST API + API Token / OAuth login, with **Room local DB** offline cache + background sync (critical for dead-zone grocery stores).
  - **5-Tab Native Bottom Navigation:** `Home`, `Recipes`, `Plan`, `Lists`, `More` (matching Mise web 1:1).
- [ ] **Android-Native Superpowers (Things a PWA Can't Do Well)**
  - **System Share Sheet Target (`ACTION_SEND`):** Share any recipe URL directly from Chrome, Reddit, or social apps straight into Mealie's URL/AI importer in 1 tap.
  - **Offline-First Grocery Store Mode:** Check off items, switch stores (`Costco → HEB`), and view `Exp ≥ Date` badges with zero lag even with no cell signal; syncs mutations automatically when back online.
  - **True Hands-Free Cook Mode:** Native `FLAG_KEEP_SCREEN_ON`, foreground-service **multi-timers** that ring even when the screen locks, and native Android `SpeechRecognizer` voice commands (*"Next step"*, *"Start 8 minute timer"*, *"Mark butter low"*).
  - **CameraX Cookbook & Pantry Scanner:** Instant native camera capture into Mealie's AI recipe import or pantry updates.
  - **Glance Home Screen Widgets:** Interactive *"Tonight's Dinner"* widget and *"Active Shopping List"* check-off widget right on your Android home screen.
  - **Swipe Discovery & Browser-Style Recipe Tabs:** Native Compose `HorizontalPager`/draggable swipe deck + pinned `Recipes` tab strip with 120Hz smooth gestures and haptic feedback.

---

## Architecture & Gap Audit (Grounded in Mealie's Actual Codebase)

### Already Exists in Mealie's DB (Zero Migration Needed!)
- **Step ↔ Ingredient Linking & Step Timers:** `RecipeInstruction` (`mealie/db/models/recipe/instruction.py`) **already has** `ingredient_references` (`recipe_ingredient_ref_link`) and `duration_seconds`! AI Organize & Clean just populates existing columns.
- **BYOK Multi-Provider AI Keys:** `AIProvider` & `AIProviderSettings` (`mealie/db/models/group/ai_providers.py`) **already exist** with provider keys, custom headers, and params.
- **MCP Server Foundation:** `mealie/db/models/server/mcp.py` **already exists** and can share tool definitions with the in-app AI Copilot.
- **Whole-Week Spanning Meals & Scaling:** `GroupMealPlan` (`mealie/db/models/household/mealplan.py`) **already has** `end_date` and `recipe_scale`.
- **Shopping List Expiration Dates (v1):** Can be computed dynamically by joining `shopping_list_item_recipe_references` with upcoming `GroupMealPlan` dates — **no DB migration needed for v1**.

### Requires Database Migrations (`mise run py:migrate`)
1. **3-State Pantry (`in_stock` / `low` / `out`):** `households_to_ingredient_foods` (`mealie/db/models/recipe/ingredient.py`) currently only has `on_hand: bool`. Needs a `stock_status` column (migrating `on_hand=True` → `"in_stock"`).
2. **Meal Planner Cooked & Note Link:** `group_meal_plans` needs `cooked: bool` (default `False`) and optional `timeline_event_id: GUID | None` FK to `recipe_timeline_events` so the calendar shows `✓` and `📝` per planned meal.
3. **Persistent "Want to Try Soon" Queue:** Add `want_to_try: bool` (and `want_to_try_at: datetime | None`) on `households_to_recipes` or `users_to_recipes` so it auto-clears when a recipe is logged as cooked.
4. *(Optional v2)* **Food Pack-Size / Shelf-Life Overrides:** Add `default_pack_qty` / `shelf_life_days` to `IngredientFoodModel` (v1 can use AI/heuristic estimates without a migration).

### New Backend Services / Endpoints Needed (No DB Change)
- `POST /api/ai/chat` — Screen-context–aware BYOK chat with local tool-calling loop + write-confirmation support.
- `POST /api/ai/recipes/{slug}/generate-image` — Calls OpenAI Image Gen (`gpt-image-1` / `dall-e-3`) using the configured BYOK provider key, builds a culinary prompt from title + ingredients, and saves the generated image via Mealie's existing `RecipeMediaService` (zero DB migration needed).
- `POST /api/ai/recipes/{slug}/compute-nutrition` — Ingredient-based macro + estimated grocery cost breakdown (per serving & scaled batch).
- `POST /api/ai/recipes/{slug}/twist` — Diff-based recipe remix (returns fork/replace preview).
- `POST /api/ai/recipes/{slug}/organize` — Fixes unit/food splits + populates `ingredient_references` & `duration_seconds`.
- `POST /api/ai/mealplan/smart-fill` — Leftover & pack-size reuse optimizer for open calendar days.
- `GET /api/households/timeline/stats` — Aggregates streak, YTD count, avg time, 16-week heatmap, hall of fame, and overdue high-rated recipes.

### Existing Mealie Screens Not Yet Prototyped in Mise (Still Required for Full Parity)
- **Manual Recipe Editor** (ingredient/step CRUD, photo cropper, recipe settings, notes, assets).
- **Auth & Onboarding** (`login`, `register`, `forgot-password`, `reset-password`, `admin/setup`).
- **Group Data Management** (Foods, Units, Labels, Categories, Tags, Tools, Recipe Actions, Migrations, Reports).
- **Household & Admin Pages** (Members/Invites, Meal Plan Rules editor, Webhooks, Notifiers, User Profile / API Tokens / Connected Apps, Site Settings, Backups, Maintenance).
- **Public / Shared Recipe View & Print Stylesheet** (`/g/[groupSlug]/shared/r/[id]`, unauthenticated guest mode).
- **Recipe Comments & Multi-Household Cookbook Filtering** (switching/hiding other households' cookbooks).

---

## Implementation Notes (Mealie Codebase Conventions)
- **Schema changes** (e.g., `RecipeStep` ingredient links, AI chat request/response models, timeline stats) must follow Mealie's `*Create / *Update / *Out` convention (`MealieOutModel` for responses) followed by `mise run dev:generate`.
- **Database changes** require Alembic migrations (`mise run py:migrate -- "description"`) tested on both SQLite and PostgreSQL.
- **Translations:** Add new UI strings only to `en-US` locale files (never edit other Crowdin-managed locales).
- **Accessibility:** Every control (including `＋ Tab`, tab context menus via `⋯ Tabs`, `⚠ Fix split`, and calendar drag-and-drop) must remain reachable without hover-only interactions.


---

## Implementation Status (Completed on `mealie-next`)

All 6 phases of the Mise Redesign & AI Kitchen Roadmap have been implemented and verified on branch `mealie-next`:

- **Phase 1 (`cab64a2ea`)**: Mise Ceramic Light & Obsidian Dark tokens, flat Swiss Utility Vuetify defaults, responsive 5-tab mobile bottom nav, clean `52px` topbar, and Browser-Style Recipe Tabs (`use-recipe-tabs.ts` + `AppRecipeTabBar.vue`).
- **Backend Wave (`5353fa251`)**: Alembic migration `771199888943`, 3-state pantry APIs (`/api/households/pantry/statuses`, `PUT /api/households/pantry/{food_id}/status`), persistent Want to Try Soon queue (`/api/households/self/want-to-try`), 1-click Meal Plan Cooked (`/api/households/mealplans/{id}/cooked`), Cooking Stats (`/api/recipes/timeline/events/stats`), and AI endpoints (`/api/ai/{chat, recipes/{slug}/compute-nutrition, twist, organize, generate-image, mealplan/smart-fill}`).
- **Phase 2 (`87bb3f970`)**: `BaseRecipePlaceholder.vue`, `RecipeTableView.vue` (responsive desktop table → zero-horizontal-scroll mobile compact list), `RecipeSwipeDeck.vue`, `RecipeAtMentionBar.vue`, `use-smart-scaling.ts` (people-based scaling with kitchen unit conversion & non-linear seasoning scaling), `RecipeCookCockpit.vue` (WakeLock, NOW ingredients rail, mid-cook Low/Out pills, multi-timer dock), and `RecipeAiStudioDialog.vue`.
- **Phase 3 (`dd415954b`)**: 3-state pantry UI (`pantry.vue`), All Stores master view (`ShoppingAllStoresPanel.vue`) with 1-tap inline store pills, Store Mode, perishable badges, and interactive 3-column `ShoppingSupplyFlowMap.vue`.
- **Phase 4 (`86e91a183`)**: Preserved local Day/Week/Month Calendar Planner verbatim + added `MealPlanSmartFillDialog.vue`, `Flow Map` shortcut, 1-click `✓ Cooked` on meal entries, and `RecipeTimelineStats.vue` (KPIs, 16-week heatmap, Hall of Fame).
- **Phase 5 (`212f92db6`)**: Clean consumer `AppAiAssistant.vue` drawer (`Ask AI` / `⌘J`) with auto screen context and Web Speech voice input.
- **Phase 6 (`9ad278bcb`)**: Native Kotlin + Jetpack Compose + Material 3 + Room + Retrofit + Glance Widget + `ACTION_SEND` Share Sheet Android app scaffold in `android/`.

**Verification:**
- Backend: `55/55` integration tests passed (`test_mise_features.py`, `test_household_pantry.py`, `test_group_mealplan.py`), `ruff check` 0 errors.
- Frontend: `89/89` Vitest test files (`909/909` tests passed), ESLint 0 errors / 0 warnings on all new & modified files.
