import { FormEvent, ReactNode, useEffect, useRef, useState } from 'react'
import { DraftValues, readDraft, writeDraft, removeDraft, sameValues, draftFields } from './draftStorage'

type EditorDialogProps = {
  draftKey: string
  title: string
  eyebrow: string
  icon: string
  initialValues: DraftValues
  loading: boolean
  submitLabel: string
  onClose: () => void
  onSubmit: (event: FormEvent<HTMLFormElement>) => Promise<boolean>
  children: (values: DraftValues, update: (patch: DraftValues) => void) => ReactNode
}

export function EditorDialog({ draftKey, title, eyebrow, icon, initialValues, loading, submitLabel, onClose, onSubmit, children }: EditorDialogProps) {
  const [draft, setDraft] = useState(() => readDraft(draftKey))
  const [values, setValues] = useState<DraftValues>(() => ({ ...initialValues, ...draft?.values }))
  const [status, setStatus] = useState(draft ? 'Восстановлен черновик с этого устройства. Проверьте его перед сохранением.' : '')
  const [storageFailed, setStorageFailed] = useState(false)
  const [hasFile, setHasFile] = useState(false)
  const [submitError, setSubmitError] = useState('')
  const baseline = useRef(initialValues)
  const formRef = useRef<HTMLFormElement>(null)
  const dialogRef = useRef<HTMLElement>(null)
  const submitted = useRef(false)
  const dirty = !sameValues(values, baseline.current) || hasFile
  const stale = draft && !sameValues(draft.base, draftFields(baseline.current))

  useEffect(() => {
    if (submitted.current) return
    if (!sameValues(values, baseline.current)) {
      const saved = writeDraft(draftKey, values, baseline.current)
      setStorageFailed(!saved)
      if (saved && !draft) setStatus('Черновик сохранён на этом устройстве. В курс изменения попадут после сохранения.')
    } else {
      removeDraft(draftKey)
    }
  }, [draftKey, values, draft])

  useEffect(() => {
    if (!dirty) return
    const warn = (event: BeforeUnloadEvent) => { event.preventDefault(); event.returnValue = '' }
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  useEffect(() => {
    const previousFocus = document.activeElement
    const initialFocus = formRef.current?.querySelector<HTMLElement>('input:not(:disabled):not([type="hidden"]), textarea:not(:disabled), select:not(:disabled)')
    initialFocus?.focus()
    return () => { if (previousFocus instanceof HTMLElement) previousFocus.focus() }
  }, [])

  useEffect(() => {
    const escape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') { event.preventDefault(); close() }
      if (event.key === 'Tab') {
        const controls = Array.from(dialogRef.current?.querySelectorAll<HTMLElement>('button:not(:disabled), input:not(:disabled):not([type="hidden"]), textarea:not(:disabled), select:not(:disabled), [tabindex="0"]') ?? [])
          .filter((element) => element.getClientRects().length > 0 && !element.matches(':disabled'))
        const first = controls[0]
        const last = controls.at(-1)
        if (!first) { event.preventDefault(); dialogRef.current?.focus(); return }
        if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus() }
        if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus() }
      }
    }
    window.addEventListener('keydown', escape)
    return () => window.removeEventListener('keydown', escape)
  })

  function close() {
    if (loading) return
    if (dirty && !window.confirm(storageFailed
      ? 'Есть несохранённые изменения. Черновик сохранить не удалось. Закрыть редактор?'
      : 'Закрыть редактор? Текст останется в черновике на этом устройстве. Файл при восстановлении нужно выбрать заново.')) return
    onClose()
  }

  function discard() {
    if (!window.confirm('Удалить локальный черновик и вернуть сохранённые данные?')) return
    removeDraft(draftKey)
    setDraft(null)
    setValues(baseline.current)
    setHasFile(false)
    formRef.current?.reset()
    setStatus('Локальный черновик удалён.')
    setSubmitError('')
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitError('')
    try {
      if (await onSubmit(event)) {
        submitted.current = true
        removeDraft(draftKey)
      }
    } catch (error) {
      setSubmitError(error instanceof Error ? error.message : 'Не удалось сохранить изменения')
    }
  }

  return <div className="modal-backdrop" role="presentation" onMouseDown={(event) => { if (event.target === event.currentTarget) close() }}>
    <section ref={dialogRef} tabIndex={-1} className="create-dialog block-dialog" role="dialog" aria-modal="true" aria-label={title}>
      <button type="button" className="close-modal" disabled={loading} onClick={close} aria-label="Закрыть">×</button>
      <div className="wizard-head"><span className="dialog-icon">{icon}</span><div><p>{eyebrow}</p><h2>{title}</h2></div></div>
      {(status || storageFailed) && <div className="draft-status" role="status">{storageFailed ? 'Не удалось сохранить черновик на устройстве. Сохраните изменения перед закрытием.' : status}{values.blockType === 'TEST' && <p>{values.taskType === 'METHOD' ? 'Числа и ответы для дополнительной проверки сохраняются только после сохранения блока.' : 'Правильный ответ не входит в черновик. Проверьте его перед сохранением.'}</p>}{stale && <p>Сохранённые данные изменились с момента создания черновика.</p>}{dirty && <button type="button" disabled={loading} onClick={discard}>Сбросить черновик</button>}</div>}
      <form ref={formRef} className="course-form" onSubmit={(event) => void submit(event)} onChange={(event) => {
        const field = event.target
        if (!(field instanceof HTMLInputElement || field instanceof HTMLTextAreaElement || field instanceof HTMLSelectElement) || !field.name) return
        if (field instanceof HTMLInputElement && field.type === 'file') { setHasFile(Boolean(field.files?.length)); return }
        if (field instanceof HTMLInputElement && field.type === 'radio' && !field.checked) return
        setValues((current) => ({ ...current, [field.name]: field instanceof HTMLInputElement && field.type === 'checkbox' ? field.checked : field.value }))
      }}>
        <fieldset className="editor-fields" disabled={loading}>{children(values, patch => setValues(current => ({ ...current, ...patch })))}</fieldset>
        {hasFile && <p className="editor-hint">Выбранный файл загрузится при сохранении. В локальном черновике сохраняется только текст.</p>}
        {submitError && <p className="asset-error" role="alert">{submitError}</p>}
        <div className="form-actions"><button type="button" className="secondary-button" disabled={loading} onClick={close}>Закрыть</button><button className="primary-button" disabled={loading}>{loading ? 'Сохраняем…' : submitLabel}</button></div>
      </form>
    </section>
  </div>
}
