import { useLocalStorage } from "@vueuse/core";

export type MiseAccent = "persimmon" | "cobalt" | "emerald";
export type MiseNavLayout = "rail" | "topnav";

export const MISE_ACCENTS: Record<MiseAccent, { label: string; light: string; dark: string }> = {
  persimmon: { label: "Persimmon", light: "#E85D04", dark: "#FF7A2F" },
  cobalt: { label: "Cobalt", light: "#2563EB", dark: "#60A5FA" },
  emerald: { label: "Emerald", light: "#059669", dark: "#34D399" },
};

let _accent: ReturnType<typeof useLocalStorage<MiseAccent>> | null = null;
let _railCollapsed: ReturnType<typeof useLocalStorage<boolean>> | null = null;
let _navLayout: ReturnType<typeof useLocalStorage<MiseNavLayout>> | null = null;

export function useMisePreferences() {
  if (!_accent) _accent = useLocalStorage<MiseAccent>("mealie.mise.accent", "persimmon");
  if (!_railCollapsed) _railCollapsed = useLocalStorage<boolean>("mealie.mise.railCollapsed", false);
  if (!_navLayout) _navLayout = useLocalStorage<MiseNavLayout>("mealie.mise.navLayout", "rail");

  const accent = _accent;
  const railCollapsed = _railCollapsed;
  const navLayout = _navLayout;

  function applyAccent(val: MiseAccent = accent.value) {
    if (typeof document !== "undefined") {
      document.documentElement.setAttribute("data-accent", val);
    }
    try {
      const theme = useTheme();
      const preset = MISE_ACCENTS[val] || MISE_ACCENTS.persimmon;
      if (theme.themes.value.light) {
        theme.themes.value.light.colors.primary = preset.light;
      }
      if (theme.themes.value.dark) {
        theme.themes.value.dark.colors.primary = preset.dark;
      }
    }
    catch {
      // Safe when called outside Vuetify setup context (e.g. unit tests)
    }
  }

  function setAccent(val: MiseAccent) {
    accent.value = val;
    applyAccent(val);
  }

  function toggleRailCollapsed() {
    railCollapsed.value = !railCollapsed.value;
  }

  function setNavLayout(layout: MiseNavLayout) {
    navLayout.value = layout;
  }

  return {
    accent,
    railCollapsed,
    navLayout,
    applyAccent,
    setAccent,
    toggleRailCollapsed,
    setNavLayout,
  };
}
