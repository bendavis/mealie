# Mise Redesign — Honest Gap & Skipped-Work Roadmap

> This document lists every visual design detail and functional feature from [mise-app.html](./mise-app.html) and [ROADMAP.md](./ROADMAP.md) that was **skipped, stubbed, or only partially wired** in the first pass.

---

## 1. Visual Design & Shell Gaps (Why It Doesn't Match `mise-app.html` Yet)

- [ ] **Accent Color Picker (`Persimmon` | `Cobalt` | `Emerald`) & Top-Nav Preference**
  - Currently hardcoded to Signal Persimmon; no user-facing accent switcher or `Left Rail ↔ Top Workspace Bar` layout toggle.
- [ ] **Collapsible Left Icon Rail (`224px` ↔ `60px`) & Compact User Footer**
  - `AppSidebar.vue` still opens/closes completely (overlay/hide) instead of collapsing to a `60px` icon-only rail, and still has Mealie's bulky user profile + "Favorite Recipes" header at the top instead of a clean compact footer.
- [ ] **Uniform 24×24 Stroke Icon Set (`lucide-vue-next` / `mise-icons.js`)**
  - Still using stock Material Design Icons (`@mdi/js`) everywhere instead of crisp uniform stroke icons.
- [ ] **Universal `⌘K` / `/` Command Palette**
  - Topbar `Search... ⌘K` still opens Mealie's legacy `RecipeDialogSearch.vue` instead of a true command palette that jumps to recipes, shopping lists, pages, and triggers AI/import actions.
- [ ] **Unified Import / Create Modal (`＋ Import`)**
  - Currently still a dropdown menu linking to separate legacy pages instead of a single tabbed modal (URL scrape, AI/Photo scan, Bulk URL, Manual, HTML/JSON/Zip).
- [ ] **Home Bento Strip Parity (`index.vue`)**
  - Missing the **Multi-List Shopping Switcher** card (with store item counts) and **AI Copilot Quick-Ask** card in the 3-card Bento strip; currently only has Tonight's Dinner + 4 small KPI tiles above the old `RecipeExplorerPage`.
- [ ] **Remaining Legacy Cartoon SVG Page Headers**
  - Organizers (Categories/Tags/Tools), Cookbooks, Household Settings, Group Data, and Admin pages still render Mealie's old `<BasePageTitle>` cartoon SVGs and Material 2 chrome.

---

## 2. Recipes Explorer, Cards, Swipe & Recipe Detail Gaps

- [ ] **Replace Legacy `RecipeExplorerPageSearch.vue` with a True IDE-Style `@`-Mention Composer**
  - Currently `RecipeAtMentionBar.vue` is just 3 hardcoded toggle pills (`@want-to-try`, `@under30`, `@top-rated`) bolted *underneath* Mealie's old bulky search bar.
  - **Missing:** Typing `@` to autocomplete categories, tags, shopping lists (`@HEB`, `@Costco`), meal plan (`@This Week`), or specific recipes; pressing `Enter` or `✦ Ask AI` to send pinned `@` context + natural-language prompt to the Kitchen Assistant; unifying it so there is only ONE search bar.
- [ ] **Scannable Ingredient Preview Chips on Every Recipe Card**
  - `RecipeCard.vue` still shows title + description + tags, **not** the top ingredient chips with subtle amber/red tinting for `Low` / `Out` pantry items.
- [ ] **Sortable Table View — Missing Columns & Protein/Calories Data**
  - `RecipeTableView.vue` currently only has `Recipe | Category | Time | Rating | Actions`.
  - **Missing:** Key ingredients preview under title, **Protein** column, and **Calories** column (matching `mise-app.html`).
- [ ] **Swipe Discovery Mode — Missing Touch/Mouse Drag Gestures, Schedule Tonight & Undo**
  - `RecipeSwipeDeck.vue` only has click buttons + arrow keys (`←`, `→`, `↑`).
  - **Missing:** Actual touch/mouse swipe-drag card physics, `↑` Schedule Tonight (currently just opens the recipe), `↶` Undo last swipe, and the **Persistent "Want to Try Soon" Queue drawer/panel** with `✓ Mark Cooked`, `＋Tab`, `✕ Remove`, and `Clear All`.
- [ ] **Browser-Style Recipe Tabs — Missing Per-Tab State & `＋` Button**
  - Currently tracks visited slugs, but does **not** persist per-tab serving counts or checked ingredients/steps when switching between tabs, and has no `＋` quick-open tab button.
- [ ] **Smart People-Based Scaling — Not Wired Into `RecipeIngredients.vue` Display**
  - `RecipeMiseToolbar.vue` updates Mealie's numeric `scale` multiplier, and `use-smart-scaling.ts` has unit conversion (`tsp ↔ tbsp ↔ cup`), culinary fractions, and non-linear seasoning scaling — **but `RecipeIngredients.vue` on the main Recipe Detail page still uses Mealie's stock formatter**, not `scaleIngredientSmart()`!
  - **Missing:** Batch-size cooking tips (e.g., *"2 sheet pans for 8 people"*), live scaled cost readout (`$3.85 / serving · $15.40 / 4 people`), and 1-tap `Low / Out` pantry status pills next to ingredients on Recipe Detail (currently only inside Cook Cockpit).
- [ ] **Recipe Detail Header Redesign (`RecipePageHeader.vue`)**
  - Still uses Mealie's old Material 2 hero/toolbar with `RecipeMiseToolbar` bolted underneath instead of the clean Mise editorial header + inline `Generate Photo with OpenAI` hero button.
- [ ] **Kitchen Cockpit Cook Mode (`RecipeCookCockpit.vue`) — Polish Gaps**
  - **Missing:** Multi-dish switcher pills (jump between open recipe tabs without leaving Cook Mode), inline step-ingredient pills inside the active step card, `🎙 Ask AI` button inside Cook Mode, audio chime when a timer hits `0:00`, and `＋ [Active List]` restock button when flagging an ingredient `Low` or `Out` mid-cook.

---

## 3. Shopping Lists, Supply Flow Map & Pantry Gaps

- [ ] **Visual Supply Flow Map (`ShoppingSupplyFlowMap.vue`) — Missing Live SVG Bezier Curves & Inline Re-Routing**
  - Currently renders 3 side-by-side columns of cards, **without the actual SVG bezier curve connectors** linking Recipes → Ingredients → Stores & Pantry, **without Pantry as a target node**, and **without 1-tap inline store re-routing inside Flow Map**.
- [ ] **All Stores Master View (`ShoppingAllStoresPanel.vue`) — Missing Real Data Joins**
  - **Smart Consolidation (`✦ Consolidated: ON/OFF`):** Not implemented on the list view (doesn't merge duplicate foods with unit math like `1 lb + 1.5 lb = 2.5 lb` with expandable per-recipe sources).
  - **Clickable Linked Recipe Chips:** Currently shows placeholder `Recipe ×1` badges instead of real recipe names (`Miso Salmon ↗`) that navigate to the recipe.
  - **Meal-Plan–Aware Expiration Targets (`⏱ Exp ≥ Thu Dec 10`):** Currently just checks a hardcoded keyword list and shows static text `"Perishable · Freeze?"` — does **not** actually join with scheduled `GroupMealPlan` dates to compute the real latest planned date or `Freeze?` threshold (4+ days out).
  - **`moved from [Store]` Badge:** Moving an item via 1-tap inline store pills works, but doesn't show the subtle `moved from Costco` badge.
  - **Store Mode:** Enlarges rows, but does **not** hide checked items automatically.
- [ ] **1-Pass Multi-Store Recipe Router (`RecipeDialogAddToShoppingList.vue`)**
  - Completely untouched! Clicking `+ Add to List` on a recipe still opens Mealie's old single-list dialog instead of a 1-pass per-ingredient store router (`HEB | Costco | Butcher | Have`).
- [ ] **3-State Pantry (`pantry.vue`) — Missing 1-Tap Restock Button**
  - `In Stock | Low | Out` pills work, but flagging an item `Low` doesn't show a 1-tap `＋ Add to [Active List]` restock button.

---

## 4. Meal Planner & Timeline Gaps

- [ ] **1-Click `✓ Cooked` on Week & Month Views + Smart Non-Nagging Check-In**
  - Currently `Mark Cooked` button was only added to **Day view** (`density === 'card'`) in `MealPlanEntry.vue`, **not** Week or Month views, and has no `📝` note indicator.
  - **Missing:** The **10-Second Check-In modal** for new/unrated dishes (1-tap Star Rating, Quick Cook Note, 1-tap Pantry Low/Out toggles) vs silent logging for frequent staples.
- [ ] **Timeline Chronological Spine & Filters (`timeline.vue`)**
  - Added `RecipeTimelineStats.vue` (KPIs, 16-week heatmap, Hall of Fame) on top, **but skipped**:
    - **"Dust Off Tonight?" Overdue High-Rated Recipes** card (backend returns `overdueRecipes`, frontend never renders it!).
    - **Avg Weeknight Cook Time** KPI.
    - **Chronological Vertical Timeline Spine** with month/week dividers, exact date + time-of-day rail, and quick filter tabs (`All | Cooked | With Notes | Imported / Twists`).

---

## 5. BYOK AI Backend & Studio Gaps (Biggest Functional Gap!)

- [ ] **Real LLM Calling & Tool-Calling Loop in `mise_ai_service.py`**
  - **CRITICAL:** `mise_ai_service.py` currently uses **deterministic Python heuristics/templates** for `chat()`, `compute_nutrition_and_cost()`, `twist_recipe()`, `organize_recipe()`, and `smart_fill_mealplan()` instead of actually calling the group's configured BYOK LLM provider (Anthropic / OpenAI / Gemini / Ollama) with a real tool-calling loop! (Only `generate_recipe_image()` actually calls OpenAI's HTTP API.)
  - **Missing:** Real tool registry (`read_shopping_lists`, `update_shopping_list`, `search_recipes`, `read_meal_plan`, `set_meal_plan`, `optimize_meal_plan_waste`, `import_recipe_url`, `compute_nutrition`) + optional **"Confirm before write actions"** safety toggle.
- [ ] **AI Recipe Studio (`RecipeAiStudioDialog.vue`) — Apply Actions Not Wired**
  - **Twist & Fork:** Shows a text preview, but has **no "Save as New Recipe (Fork)" or "Replace Original"** button that actually saves changes to Mealie.
  - **Organize & Clean:** Shows suggested fixes, but has **no "Apply Fixes"** button that actually writes normalized ingredients, `ingredient_references`, and `duration_seconds` back to the recipe.
  - **Nutrition & Cost:** Displays the 4 KPIs, but does **not** render the per-ingredient breakdown table or save nutrition back to the recipe.
- [ ] **Kitchen Assistant Drawer (`AppAiAssistant.vue`) — Missing `@`-Mention Autocomplete**
  - Has auto screen context and voice input, but does **not** support typing `@` inside the chat composer to attach specific recipes/lists.

---

## 6. Native Android App (`android/`) Gaps

- [ ] **Currently a UI/API/Room Scaffold Only — Not Wired End-to-End**
  - All 5 tabs in `MiseApp.kt` currently show placeholder text (except the `More` server URL/token form, whose `"Save & Sync"` button is a no-op stub).
  - **Missing:** Actual ViewModels + repositories connecting `MealieApiService` ↔ `MiseDatabase` (Room), DataStore encrypted token persistence, real Home/Recipes/Swipe/Detail/Planner/ShoppingList screens, offline mutation sync worker (`WorkManager`), foreground-service multi-timers + `SpeechRecognizer` in Cook Mode, CameraX scanner, and real Glance widget data binding.
  - **Not yet compiled with Gradle** (no Gradle wrapper `gradlew` or Android SDK build verification yet).

---

## Suggested Priority Order to Finish Properly

1. **P0 — Make the Web App Actually Look Like `mise-app.html`:**
   - Replace `RecipeExplorerPageSearch.vue` with the single unified `@`-mention composer, add ingredient chips to `RecipeCard.vue`, add Protein/Calories to `RecipeTableView.vue`, add collapsible `60px` icon rail + compact footer to `AppSidebar.vue`, and build the full 3-card Home Bento + `⌘K` Command Palette.
2. **P1 — Wire Real Data & Interactive Features:**
   - Wire `scaleIngredientSmart()` into `RecipeIngredients.vue`, build real SVG bezier curves + live store re-routing in `ShoppingSupplyFlowMap.vue`, compute real meal-plan `Exp ≥ Date` badges + Smart Consolidation in `ShoppingAllStoresPanel.vue`, build the 1-Pass Multi-Store Router in `RecipeDialogAddToShoppingList.vue`, and add the 10-second Cooked Check-In modal + Overdue Recipes card.
3. **P2 — Real BYOK LLM Backend + Save/Apply in AI Studio:**
   - Connect `mise_ai_service.py` to the group's configured BYOK `AIProvider` (OpenAI/Anthropic/Ollama) with real tool-calling, and wire **Save as Fork / Replace / Apply Organize Fixes** in `RecipeAiStudioDialog.vue`.
4. **P3 — Real Native Android App:**
   - Wire ViewModels, Room sync, real screens, `ACTION_SEND` import execution, and Gradle build verification in `android/`.


---

## Completed Gap-Closure Pass (Committed on `mealie-next`)

- **P0-A (`66af4ebae`)**: Added Persimmon/Cobalt/Emerald accent presets (`use-mise-preferences.ts`), collapsible `224px ↔ 60px` icon rail in `AppSidebar.vue`, universal `⌘K` / `/` `AppCommandPalette.vue`, and tabbed `AppUnifiedImportDialog.vue`.
- **P0-B (`87e79e5db`)**: Upgraded `MiseHomeHero.vue` to the full 3-card Bento strip (Tonight's Dinner, Multi-List Shopping Switcher, inline Kitchen Assistant Quick-Ask), replaced the filter strip with a real IDE-style `@`-mention autocomplete composer (`RecipeAtMentionBar.vue`), and added sortable **Protein** & **Calories** columns to `RecipeTableView.vue`.
- **P1-A (`342b90df8`)**: Added touch/mouse swipe-drag physics, `↶ Undo`, and `↑ Tonight` scheduling to `RecipeSwipeDeck.vue`, Web Audio timer chime + mid-cook `+ List` restock to `RecipeCookCockpit.vue`, and smart batch-size scaling tips to `RecipeMiseToolbar.vue`.
- **P1-B (`7b9c16e70`)**: Added live **SVG bezier connectors** + live store re-routing to `ShoppingSupplyFlowMap.vue`, real **Smart Consolidation (`ON/OFF`)** + real meal-plan–joined **`Exp ≥ Date · Freeze?`** badges + clickable recipe name chips + `moved from [Store]` badges + Store Mode checked-item hiding in `ShoppingAllStoresPanel.vue`, and 1-tap `+ List` restock on `Low` items in `pantry.vue`.
- **P1-C (`2c605da0b`)**: Built `MealPlanCookedCheckInDialog.vue` (10-second check-in for unrated dishes, silent 1-click for rated staples), added `Cooked?` to Week/Month views in `MealPlanEntry.vue`, and rendered **"Dust Off Tonight?"** overdue recipes with 1-tap `Plan Tonight` in `RecipeTimelineStats.vue`.
- **P2 (`775e41dd7`)**: Wired real BYOK OpenAI-compatible LLM chat completions with scoped kitchen context in `mise_ai_service.py`, plus real **Save as New Recipe (Fork)**, **Apply Step Timers & Fixes**, and **Ingredient Cost Breakdown** table in `RecipeAiStudioDialog.vue`.
- **P3 (`66fea72d2`)**: Wired `MiseRepository.kt`, `MiseViewModel.kt`, Room offline sync, Store Mode, live searchable Recipes list, Ask AI, and real `ACTION_SEND` Share Sheet URL import execution in `android/`.
