import { describe, expect, it, vi, beforeEach } from "vitest";
import { mount } from "@vue/test-utils";
import AppRecipeTabBar from "../AppRecipeTabBar.vue";
import { useRecipeTabs } from "~/composables/use-recipe-tabs";

const pushMock = vi.fn();

vi.stubGlobal("useRoute", () => ({ path: "/g/home", params: { groupSlug: "home" } }));
vi.stubGlobal("useRouter", () => ({ push: pushMock }));
vi.stubGlobal("useNuxtApp", () => ({
  $globals: { icons: { silverwareForkKnife: "M0", close: "M1", dotsHorizontal: "M2" } },
}));

describe("AppRecipeTabBar", () => {
  beforeEach(() => {
    pushMock.mockReset();
    const { closeAll } = useRecipeTabs();
    closeAll();
  });

  it("closes a tab when clicking its X button without navigating to it", async () => {
    const { openTabs, openTab } = useRecipeTabs();
    openTab({ slug: "caesar-salad", groupSlug: "home", name: "Caesar Salad" });
    openTab({ slug: "salmon-with-rice", groupSlug: "home", name: "Salmon With Rice" });

    const wrapper = mount(AppRecipeTabBar, {
      props: { groupSlug: "home" },
      global: {
        mocks: {
          $globals: { icons: { silverwareForkKnife: "M0", close: "M1", dotsHorizontal: "M2" } },
        },
        stubs: {
          "v-icon": { template: "<span><slot /></span>" },
          "v-menu": { template: "<div><slot /></div>" },
          "v-btn": { template: "<button><slot /></button>" },
          "v-list": { template: "<div><slot /></div>" },
          "v-list-item": { template: "<div><slot /></div>" },
          "v-divider": { template: "<hr />" },
        },
      },
    });

    const closeBtns = wrapper.findAll(".mise-rtab__close");
    expect(closeBtns).toHaveLength(2);

    await closeBtns[0]!.trigger("click");
    expect(openTabs.value.map(t => t.slug)).toEqual(["salmon-with-rice"]);
    expect(pushMock).not.toHaveBeenCalled();
  });
});
