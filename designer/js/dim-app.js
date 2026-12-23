/**
 * 独立仪表设计器页面驱动脚本。
 * 100% 同源复用 dim-editor.js、dim-schema.js 与 draft-store.js。
 */
import { initDimEditor } from "./dim-editor.js?v=td202612r6";
import {
  saveStandaloneDimDraft,
  loadStandaloneDimDraft,
} from "./draft-store.js?v=td202612r6";
import { AI_PROMPTS } from "./ai-prompt.js?v=td202612r6";

document.addEventListener("DOMContentLoaded", async () => {
  const root = document.getElementById("standaloneDimRoot");

  let saveTimer = null;
  const debouncedSaveDraft = () => {
    if (saveTimer) clearTimeout(saveTimer);
    saveTimer = setTimeout(async () => {
      if (!dimEditor) return;
      const state = dimEditor.exportDraftState();
      if (state) {
        await saveStandaloneDimDraft(
          {
            model: state.model,
            editMode: state.editMode,
            embedInXtz: true,
          },
          state.assets,
        );
      }
    }, 600);
  };

  const dimEditor = initDimEditor({
    root,
    standalone: true,
    onStateChange: () => {
      debouncedSaveDraft();
    },
  });

  // 读取独立草稿
  try {
    const { draft, assets } = await loadStandaloneDimDraft();
    if (draft && draft.model) {
      await dimEditor.importDraftState(draft, assets);
    } else {
      await dimEditor.open();
    }
  } catch (err) {
    console.warn("加载独立仪表草稿失败，打开新工程:", err);
    await dimEditor.open();
  }

  // AI 提示词弹窗绑定
  const dlgAi = document.getElementById("dlgAiGuide");
  const btnOpenAi = document.getElementById("btnOpenAiGuide");
  const btnCloseAi = document.getElementById("btnAiGuideClose");
  const promptText = document.getElementById("aiPromptText");
  const btnCopyAi = document.getElementById("btnCopyAiPrompt");
  const copyHint = document.getElementById("aiCopyHint");

  let currentAiTab = "midjourney";
  const renderAiPrompt = () => {
    if (!promptText) return;
    const pool = (typeof AI_PROMPTS === "object" && AI_PROMPTS) ? AI_PROMPTS : {};
    promptText.textContent = pool[currentAiTab] || "";
  };

  btnOpenAi?.addEventListener("click", () => {
    renderAiPrompt();
    dlgAi?.showModal();
  });
  btnCloseAi?.addEventListener("click", () => dlgAi?.close());

  document.querySelectorAll("[data-aitab]").forEach((btn) => {
    btn.addEventListener("click", () => {
      document.querySelectorAll("[data-aitab]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      currentAiTab = btn.getAttribute("data-aitab");
      renderAiPrompt();
    });
  });

  btnCopyAi?.addEventListener("click", async () => {
    const txt = promptText?.textContent || "";
    try {
      await navigator.clipboard.writeText(txt);
      if (copyHint) {
        copyHint.textContent = "✓ 已复制到剪贴板";
        setTimeout(() => (copyHint.textContent = ""), 3000);
      }
    } catch {
      if (copyHint) copyHint.textContent = "复制失败，请手动选中文本";
    }
  });

  // 3 视角弹窗关闭
  document.getElementById("btnDim3ViewClose")?.addEventListener("click", () => {
    document.getElementById("dlgDim3View")?.close();
  });
});