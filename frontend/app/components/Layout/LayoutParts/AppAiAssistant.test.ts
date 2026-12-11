import { flushPromises, mount } from "@vue/test-utils";
import { expect, test, vi } from "vitest";
import type { AiChatMessage, AiChatResponse, AiChatState } from "~/lib/api/types/ai";
import AppAiAssistant from "./AppAiAssistant.vue";

const { chat, chatState } = vi.hoisted(() => ({
  chat: vi.fn<() => Promise<AiChatResponse>>(),
  chatState: vi.fn<() => Promise<AiChatState>>(),
}));

vi.mock("~/lib/api/user/mise-ai", () => ({ useMiseAiApi: () => ({ chat, chatState }) }));

test("shows running ACP tools and renders the saved assistant reply as Markdown", async () => {
  vi.useFakeTimers();
  vi.stubGlobal("useNuxtApp", () => ({}));
  vi.stubGlobal("useRoute", () => ({ path: "/g/home", params: {} }));

  const idle: AiChatState = {
    provider: "codex", busy: false, permission: null, messages: [], activeToolCalls: [], supportsImages: false,
  };
  const tool = { id: "search", title: "Search recipes", status: "completed" } as const;
  const prompt = "Find **my recipes**";
  const reply = "## Dinner ideas\n\n- Try **tomato soup**.\n- [See recipes](/g/home)";
  let finishReply!: (response: AiChatResponse) => void;
  chat.mockImplementationOnce(() => new Promise(resolve => finishReply = resolve));
  chatState.mockResolvedValue(idle);

  const passthrough = { template: "<div><slot /></div>" };
  const wrapper = mount(AppAiAssistant, {
    props: { modelValue: false },
    global: {
      mocks: { $miseIcons: {}, $vuetify: { display: { smAndDown: false } } },
      stubs: { VNavigationDrawer: passthrough, VBtn: passthrough, VIcon: passthrough },
    },
  });

  try {
    await wrapper.setProps({ modelValue: true });
    await flushPromises();
    await wrapper.get("input").setValue(prompt);
    await wrapper.get("form").trigger("submit");
    await flushPromises();

    const userMessage: AiChatMessage = { role: "user", text: prompt, toolCalls: [], attachments: [] };
    chatState.mockResolvedValue({
      ...idle,
      busy: true,
      messages: [userMessage],
      activeToolCalls: [{ ...tool, status: "in_progress" }],
    });
    await vi.advanceTimersByTimeAsync(1500);
    expect(wrapper.get("[aria-label='Tool activity']").text()).toContain("Running");
    expect(wrapper.get(".mise-ai-msg--user").text()).toBe(prompt);

    chatState.mockResolvedValue({
      ...idle,
      messages: [
        userMessage,
        { role: "assistant", text: reply, toolCalls: [tool], attachments: [] },
      ],
    });
    finishReply({ reply, toolCalls: [tool], toolsUsed: [], mutated: false, navigateTo: null });
    await flushPromises();

    const assistant = wrapper.get(".mise-ai-msg--assistant");
    expect(assistant.get("[aria-label='Tool activity']").text()).toContain("Completed");
    expect(assistant.get("h2").text()).toBe("Dinner ideas");
    expect(assistant.get("li strong").text()).toBe("tomato soup");
    expect(assistant.get("li a").attributes("href")).toBe("/g/home");
  }
  finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  }
});

test("queues and removes photos, sends an image-only message, and leaves the filename in history", async () => {
  const revokeObjectURL = vi.fn();
  vi.stubGlobal("URL", Object.assign(class extends URL {}, {
    createObjectURL: (file: File) => `blob:${file.name}`,
    revokeObjectURL,
  }));
  vi.stubGlobal("useNuxtApp", () => ({}));
  vi.stubGlobal("useRoute", () => ({ path: "/g/home", params: {} }));
  const idle: AiChatState = {
    provider: "codex", busy: false, permission: null, messages: [], activeToolCalls: [], supportsImages: true,
  };
  chatState.mockResolvedValue(idle);
  const first = new File(["photo"], "first.png", { type: "image/png" });
  const second = new File(["photo"], "second.jpg", { type: "image/jpeg" });
  const passthrough = { template: "<div><slot /></div>" };
  const wrapper = mount(AppAiAssistant, {
    props: { modelValue: false },
    global: {
      mocks: { $miseIcons: {}, $vuetify: { display: { smAndDown: false } } },
      stubs: { VNavigationDrawer: passthrough, VBtn: passthrough, VIcon: passthrough, VAlert: passthrough },
    },
  });

  try {
    expect(wrapper.find("input[type=file]").exists()).toBe(false);
    await wrapper.setProps({ modelValue: true });
    await flushPromises();

    const input = wrapper.get("input[type=file]");
    Object.defineProperty(input.element, "files", { value: [first, second] });
    await input.trigger("change");
    expect(wrapper.get("[aria-label='Photos to send']").findAll("img")).toHaveLength(2);
    await wrapper.get("[aria-label='Remove second.jpg']").trigger("click");
    expect(revokeObjectURL).toHaveBeenCalledWith("blob:second.jpg");

    chat.mockRejectedValueOnce(new Error("Offline"));
    await wrapper.get("form").trigger("submit");
    await flushPromises();
    expect(wrapper.get("[aria-label='Photos to send']").text()).toContain(first.name);

    chat.mockResolvedValueOnce({ reply: "Nice photo", toolCalls: [], toolsUsed: [], mutated: false, navigateTo: null });
    chatState.mockResolvedValue({
      ...idle,
      messages: [
        { role: "user", text: "", toolCalls: [], attachments: [first.name] },
        { role: "assistant", text: "Nice photo", toolCalls: [], attachments: [] },
      ],
    });
    await wrapper.get("form").trigger("submit");
    await flushPromises();
    expect(chat).toHaveBeenLastCalledWith("", expect.anything(), [first]);
    expect(wrapper.find("[aria-label='Photos to send']").exists()).toBe(false);
    expect(wrapper.get("[aria-label='Attached photos']").text()).toBe(first.name);
  }
  finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});
