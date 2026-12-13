export type DraftValues = Record<string, string | boolean>
export type EditorDraft = { version: 1; values: DraftValues; base: DraftValues }
type DraftStorage = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>

export function sameValues(first: DraftValues, second: DraftValues): boolean {
  const keys = new Set([...Object.keys(first), ...Object.keys(second)])
  return [...keys].every((key) => first[key] === second[key])
}

function isValues(value: unknown): value is DraftValues {
  return Boolean(value && typeof value === 'object' && !Array.isArray(value)
    && Object.values(value).every((item) => typeof item === 'string' || typeof item === 'boolean'))
}

// A shared browser must not retain grading keys or private test inputs.
export function draftFields(values: DraftValues): DraftValues {
  const { correctAnswer, hiddenTests, ...safe } = values
  return safe
}

export function readDraft(key: string, storage?: DraftStorage): EditorDraft | null {
  try {
    const raw = (storage ?? localStorage).getItem(key)
    if (!raw) return null
    const draft = JSON.parse(raw)
    return draft?.version === 1 && isValues(draft.values) && isValues(draft.base) ? { version: 1, values: draftFields(draft.values), base: draftFields(draft.base) } : null
  } catch { return null }
}

export function writeDraft(key: string, values: DraftValues, base: DraftValues, storage?: DraftStorage): boolean {
  try {
    (storage ?? localStorage).setItem(key, JSON.stringify({ version: 1, values: draftFields(values), base: draftFields(base) }))
    return true
  } catch { return false }
}

export function removeDraft(key: string, storage?: DraftStorage): void {
  try { (storage ?? localStorage).removeItem(key) } catch { /* The editor still works when storage is disabled. */ }
}
