import { onBeforeUnmount, onMounted, watch } from "vue";
import Mousetrap from "mousetrap";
import { useProjectStore } from "@/stores/project";
import { useSettingsStore } from "@/stores/settings";
import { useViewStore } from "@/stores/view";

export function useKeyboardShortcuts(): void {
  const viewStore = useViewStore();
  const settingsStore = useSettingsStore();
  const projectStore = useProjectStore();

  const bindShortcuts = (): void => {
    const shortcuts = settingsStore.shortcuts;
    Mousetrap.reset();

    Mousetrap.bind(shortcuts.openFile, (event) => {
      event.preventDefault();
      window.dispatchEvent(new CustomEvent("ccw:open-file"));
      return false;
    });

    Mousetrap.bind(shortcuts.saveFile, (event) => {
      event.preventDefault();
      projectStore.saveProjectSnapshot();
      return false;
    });

    Mousetrap.bind(shortcuts.undo, (event) => {
      event.preventDefault();
      projectStore.undo();
      return false;
    });

    Mousetrap.bind(shortcuts.redo, (event) => {
      event.preventDefault();
      projectStore.redo();
      return false;
    });

    Mousetrap.bind(shortcuts.fitAll, (event) => {
      event.preventDefault();
      window.dispatchEvent(new CustomEvent("ccw:fit-all"));
      return false;
    });

    Mousetrap.bind(shortcuts.resetView, (event) => {
      event.preventDefault();
      viewStore.resetView();
      window.dispatchEvent(new CustomEvent("ccw:reset-view"));
      return false;
    });

    Mousetrap.bind(shortcuts.orbitMode, () => {
      viewStore.setNavigationMode("orbit");
    });
    Mousetrap.bind(shortcuts.panMode, () => {
      viewStore.setNavigationMode("pan");
    });
    Mousetrap.bind(shortcuts.zoomMode, () => {
      viewStore.setNavigationMode("zoom");
    });
    Mousetrap.bind(shortcuts.boxMode, () => {
      viewStore.setNavigationMode("box");
    });
  };

  onMounted(bindShortcuts);

  watch(
    () => settingsStore.shortcuts,
    () => bindShortcuts(),
    { deep: true }
  );

  onBeforeUnmount(() => {
    Mousetrap.reset();
  });
}
