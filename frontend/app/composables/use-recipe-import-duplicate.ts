export class RecipeImportDuplicateError extends Error {
  constructor(public readonly slug: string, public readonly recipeName: string) {
    super("A possible duplicate recipe was found.");
  }
}

export function useRecipeImportDuplicate() {
  const duplicate = shallowRef<RecipeImportDuplicateError>();
  let continueImport: (() => Promise<void>) | undefined;

  function catchDuplicate(error: unknown, retry: () => Promise<void>) {
    if (!(error instanceof RecipeImportDuplicateError)) return false;
    duplicate.value = error;
    continueImport = retry;
    return true;
  }

  function dismiss() {
    duplicate.value = undefined;
    continueImport = undefined;
  }

  async function importAnyway() {
    const retry = continueImport;
    dismiss();
    await retry?.();
  }

  return { duplicate, catchDuplicate, dismiss, importAnyway };
}
