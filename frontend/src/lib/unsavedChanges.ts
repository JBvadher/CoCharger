import { useEffect } from 'react';

const hasUnsavedChanges = () => document.querySelector('form[data-dirty]') !== null;

/** Asks before unsaved form entries are lost. True when it is fine to leave. */
export function mayLeave(): boolean {
  return !hasUnsavedChanges() || window.confirm('You have changes that are not saved. Leave without saving them?');
}

/** The browser's own question before a reload or closing the tab. */
export function useUnsavedWarning() {
  useEffect(() => {
    const onBeforeUnload = (event: BeforeUnloadEvent) => {
      if (hasUnsavedChanges()) event.preventDefault();
    };
    window.addEventListener('beforeunload', onBeforeUnload);
    return () => window.removeEventListener('beforeunload', onBeforeUnload);
  }, []);
}
