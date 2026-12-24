import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";
import GroupAIProviderSettingsEditor from "./GroupAIProviderSettingsEditor.vue";
import type { AIProviderSettingsOut } from "~/lib/api/types/user";

const wrappers: VueWrapper[] = [];

const mocks = vi.hoisted(() => ({
  getOne: vi.fn(),
  testSavedOne: vi.fn(),
}));

vi.mock("~/composables/use-ai-providers", () => ({
  useAIProviders: () => ({ getOne: mocks.getOne, testSavedOne: mocks.testSavedOne }),
}));

const providers: Record<string, { model: string; baseUrl: string | null }> = {
  luna: { model: "gpt-5.6-luna", baseUrl: null },
  whisper: { model: "whisper-1", baseUrl: "http://ollama.local:11434/v1" },
};

function mountEditor() {
  const settings = {
    defaultProviderId: "luna",
    audioProviderId: "whisper",
    imageProviderId: null,
    enrichNonAiImports: false,
    providers: [{ id: "luna", name: "Main" }, { id: "whisper", name: "Audio" }],
  } as unknown as AIProviderSettingsOut;

  const wrapper = mount(GroupAIProviderSettingsEditor, {
    props: { modelValue: settings },
    global: {
      mocks: { $globals: { icons: { edit: "edit", delete: "delete", alert: "alert" } } },
      stubs: {
        BaseCardSectionTitle: { template: "<div><slot name=\"append-title\" /></div>" },
        BaseButton: { template: "<button type=\"button\" />" },
        BaseButtonGroup: { template: "<div />" },
        GroupAIProviderDialog: { template: "<div />" },
        VAutocomplete: { template: "<div />" },
        VCheckbox: { template: "<div />" },
        VCard: { template: "<div class=\"provider\"><slot /></div>" },
        VCardText: { template: "<div><slot /></div>" },
        VCardSubtitle: { template: "<div />" },
        VAlert: { props: ["type"], template: "<div class=\"result\" :data-type=\"type\"><slot /></div>" },
        VBtn: { template: "<button type=\"button\" class=\"test\" @click=\"$emit('click')\"><slot /></button>" },
      },
    },
  });

  wrappers.push(wrapper);
  return wrapper;
}

describe("groupAIProviderSettingsEditor", () => {
  beforeEach(() => {
    mocks.getOne.mockReset();
    mocks.testSavedOne.mockReset();
    mocks.getOne.mockImplementation(async (id: string) => ({ data: { id, name: id, ...providers[id] } }));
  });

  afterEach(() => {
    wrappers.forEach(wrapper => wrapper.unmount());
    wrappers.length = 0;
  });

  test("each provider row says which model and host it uses", async () => {
    const wrapper = mountEditor();
    await flushPromises();

    const rows = wrapper.findAll(".provider").map(row => row.text());
    expect(rows[0]).toContain("Model: gpt-5.6-luna · api.openai.com");
    expect(rows[1]).toContain("Model: whisper-1 · ollama.local:11434");
  });

  test("each provider row has a test button that shows the result", async () => {
    mocks.testSavedOne.mockResolvedValue({ data: { success: false, message: "Incorrect API key provided" } });
    const wrapper = mountEditor();
    await flushPromises();

    await wrapper.findAll(".test")[1]!.trigger("click");
    await flushPromises();

    expect(mocks.testSavedOne).toHaveBeenCalledWith("whisper");
    const result = wrapper.find(".result");
    expect(result.attributes("data-type")).toBe("error");
    expect(result.text()).toBe("Incorrect API key provided");
  });
});
