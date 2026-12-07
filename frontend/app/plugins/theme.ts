export interface ThemeConfig {
  lightPrimary: string;
  lightAccent: string;
  lightSecondary: string;
  lightSuccess: string;
  lightInfo: string;
  lightWarning: string;
  lightError: string;
  darkPrimary: string;
  darkAccent: string;
  darkSecondary: string;
  darkSuccess: string;
  darkInfo: string;
  darkWarning: string;
  darkError: string;
}

let __cachedTheme: ThemeConfig | undefined;

async function fetchTheme(): Promise<ThemeConfig | undefined> {
  const route = "/api/app/about/theme";

  try {
    const response = await fetch(route);
    const data = await response.json();
    return data as ThemeConfig;
  }
  catch {
    return undefined;
  }
}

export default defineNuxtPlugin(async (nuxtApp) => {
  nuxtApp.hook("vuetify:before-create", async ({ vuetifyOptions }) => {
    let theme = __cachedTheme;
    if (!theme) {
      theme = await fetchTheme();
      __cachedTheme = theme;
    }
    vuetifyOptions.theme = {
      defaultTheme: nuxtApp.$config.public.useDark ? "dark" : "light",
      variations: {
        colors: ["primary", "accent", "secondary", "success", "info", "warning", "error", "background"],
        lighten: 3,
        darken: 3,
      },
      themes: {
        light: {
          dark: false,
          colors: {
            primary: theme?.lightPrimary && theme.lightPrimary !== "#E58325" ? theme.lightPrimary : "#E85D04",
            accent: theme?.lightAccent && theme.lightAccent !== "#007A99" ? theme.lightAccent : "#2563EB",
            secondary: theme?.lightSecondary && theme.lightSecondary !== "#973542" ? theme.lightSecondary : "#7C3AED",
            success: theme?.lightSuccess && theme.lightSuccess !== "#43A047" ? theme.lightSuccess : "#059669",
            info: theme?.lightInfo && theme.lightInfo !== "#1976d2" ? theme.lightInfo : "#2563EB",
            warning: theme?.lightWarning && theme.lightWarning !== "#FF6D00" ? theme.lightWarning : "#D97706",
            error: theme?.lightError && theme.lightError !== "#EF5350" ? theme.lightError : "#DC2626",
            background: "#F5F6F8",
            surface: "#FFFFFF",
          },
        },
        dark: {
          dark: true,
          colors: {
            primary: theme?.darkPrimary && theme.darkPrimary !== "#E58325" ? theme.darkPrimary : "#FF7A2F",
            accent: theme?.darkAccent && theme.darkAccent !== "#007A99" ? theme.darkAccent : "#60A5FA",
            secondary: theme?.darkSecondary && theme.darkSecondary !== "#973542" ? theme.darkSecondary : "#A78BFA",
            success: theme?.darkSuccess && theme.darkSuccess !== "#43A047" ? theme.darkSuccess : "#34D399",
            info: theme?.darkInfo && theme.darkInfo !== "#1976d2" ? theme.darkInfo : "#60A5FA",
            warning: theme?.darkWarning && theme.darkWarning !== "#FF6D00" ? theme.darkWarning : "#FBBF24",
            error: theme?.darkError && theme.darkError !== "#EF5350" ? theme.darkError : "#F87171",
            background: "#0B0D10",
            surface: "#13161C",
          },
        },
      },
    };
  });
});
