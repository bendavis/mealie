import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";
import GroupJevSettings from "./GroupJevSettings.vue";

const wrappers: VueWrapper[] = [];

const mocks = vi.hoisted(() => ({
  setKey: vi.fn(),
  testKey: vi.fn(),
}));

vi.mock("~/lib/api/user/jev", () => ({
  useJevApi: () => ({ setKey: mocks.setKey, testKey: mocks.testKey }),
}));

vi.mock("~/composables/use-toast", () => ({
  alert: { success: vi.fn(), error: vi.fn() },
}));

function mountSettings(configured: boolean) {
  const wrapper = mount(GroupJevSettings, {
    props: { configured },
    global: {
      mocks: {
        $globals: { icons: { checkboxMarkedCircle: "check", alertCircle: "alert" } },
      },
      stubs: {
        VCard: { template: "<div><slot /></div>" },
        VCardTitle: { template: "<div><slot /></div>" },
        VCardText: { template: "<div><slot /></div>" },
        VChip: { template: "<span class=\"status\"><slot /></span>" },
        VAlert: { props: ["type"], template: "<div class=\"result\" :data-type=\"type\"><slot /></div>" },
        VForm: { template: "<form><slot /></form>" },
        VTextField: { props: ["label"], template: "<label class=\"key-field\">{{ label }}</label>" },
        VBtn: { template: "<button type=\"button\" @click=\"$emit('click')\"><slot /></button>" },
      },
    },
  });

  wrappers.push(wrapper);
  return wrapper;
}

describe("groupJevSettings", () => {
  beforeEach(() => {
    mocks.setKey.mockReset();
    mocks.testKey.mockReset();
  });

  afterEach(() => {
    wrappers.forEach(wrapper => wrapper.unmount());
    wrappers.length = 0;
  });

  test("shows that no key is saved, without a test button", () => {
    const wrapper = mountSettings(false);

    expect(wrapper.find(".status").text()).toBe("No key is saved");
    expect(wrapper.find(".key-field").text()).toBe("TypeSafe API Key");
    expect(wrapper.findAll("button").map(button => button.text())).not.toContain("Test Key");
  });

  test("shows a saved key without focusing the field, and offers a test", () => {
    const wrapper = mountSettings(true);

    expect(wrapper.find(".status").text()).toBe("A key is saved");
    expect(wrapper.find(".key-field").text()).toBe("Replace TypeSafe API Key");
    expect(wrapper.findAll("button").map(button => button.text())).toContain("Test Key");
  });

  test("shows the server's reason when the key test fails", async () => {
    mocks.testKey.mockRejectedValue({ data: { detail: "TypeSafe rejected the Jev API key. Check Group Settings." } });
    const wrapper = mountSettings(true);

    await wrapper.findAll("button").find(button => button.text() === "Test Key")!.trigger("click");
    await flushPromises();

    const result = wrapper.find(".result");
    expect(result.attributes("data-type")).toBe("error");
    expect(result.text()).toBe("TypeSafe rejected the Jev API key. Check Group Settings.");
  });

  test("confirms a working key", async () => {
    mocks.testKey.mockResolvedValue(undefined);
    const wrapper = mountSettings(true);

    await wrapper.findAll("button").find(button => button.text() === "Test Key")!.trigger("click");
    await flushPromises();

    expect(wrapper.find(".result").attributes("data-type")).toBe("success");
    expect(wrapper.find(".result").text()).toBe("TypeSafe accepted the saved key");
  });
});
