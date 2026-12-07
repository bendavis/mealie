import { beforeEach, describe, expect, it } from "vitest";
import { useRecipeTabs } from "~/composables/use-recipe-tabs";

describe("useRecipeTabs", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("opens, deduplicates, and updates recipe tabs", () => {
    const { openTabs, openTab } = useRecipeTabs();
    openTab({ slug: "miso-salmon", groupSlug: "home", name: "Miso Salmon" });
    openTab({ slug: "cacio-e-pepe", groupSlug: "home", name: "Cacio e Pepe" });
    openTab({ slug: "miso-salmon", groupSlug: "home", name: "Miso-Butter Salmon", imageUrl: "/img.jpg" });

    expect(openTabs.value).toHaveLength(2);
    expect(openTabs.value[0]?.name).toBe("Miso-Butter Salmon");
    expect(openTabs.value[0]?.imageUrl).toBe("/img.jpg");
  });

  it("supports closeTab, closeLeft, closeRight, closeOthers, and closeAll", () => {
    const { openTabs, openTab, closeTab, closeLeft, closeRight, closeOthers, closeAll } = useRecipeTabs();
    openTab({ slug: "a", groupSlug: "g", name: "A" });
    openTab({ slug: "b", groupSlug: "g", name: "B" });
    openTab({ slug: "c", groupSlug: "g", name: "C" });
    openTab({ slug: "d", groupSlug: "g", name: "D" });

    closeLeft("b", "g");
    expect(openTabs.value.map(t => t.slug)).toEqual(["b", "c", "d"]);

    closeRight("c", "g");
    expect(openTabs.value.map(t => t.slug)).toEqual(["b", "c"]);

    const fallback = closeTab("c", "g");
    expect(fallback?.slug).toBe("b");
    expect(openTabs.value.map(t => t.slug)).toEqual(["b"]);

    openTab({ slug: "x", groupSlug: "g", name: "X" });
    closeOthers("x", "g");
    expect(openTabs.value.map(t => t.slug)).toEqual(["x"]);

    closeAll();
    expect(openTabs.value).toEqual([]);
  });
});
