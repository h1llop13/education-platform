import { useState } from 'react'
import { caseColumns, caseRows, encodeRows, languageNames, Language, Practice, practiceSummary, sumExample, trialInputs } from './practice'
import type { DraftValues } from './draftStorage'

type Feedback = { status: string; actual: number | null; detail: string | null }
type Result = { verdict: string; submitted: boolean; examples: Feedback[] }
type TrialResult = { status: string; value: number | null; console: string | null; detail: string | null }
type Entry = { id: number; source: string; verdict: string; author: string; time: string }
type Request = <T>(path: string, token?: string, init?: RequestInit) => Promise<T>
const labels: Record<string, string> = {
  ACCEPTED: 'Верно', WRONG_ANSWER: 'Неверный результат', HIDDEN_FAILED: 'Примеры из урока пройдены, но на других числах решение не прошло проверку',
  LIMIT: 'Превышен лимит времени или памяти', TIME_LIMIT: 'Превышено время выполнения',
  INVALID_OUTPUT: 'Верните целое число и уберите лишний вывод',
  RUNTIME_ERROR: 'Ошибка выполнения', COMPILATION_ERROR: 'Ошибка компиляции',
}

type PracticeEditorProps = { values: DraftValues; update: (patch: DraftValues) => void }

function CaseEditor({ name, values, update }: PracticeEditorProps & { name: 'examples' | 'hiddenTests' }) {
  const visible = name === 'examples'
  const title = visible ? 'Примеры в уроке' : 'Дополнительная проверка'
  const limit = visible ? 4 : 6
  const text = String(values[name] ?? '')
  const rows = caseRows(text)
  const save = (next: string[][]) => update({ [name]: encodeRows(next) })
  return <section className="case-editor" aria-label={title}>
    <div className="case-heading">
      <strong>{title}</strong>
      <span className={visible ? 'shown' : ''}>{visible ? 'Студент видит' : 'Студент не видит'}</span>
    </div>
    <p>{visible
      ? 'Студент увидит числа и верный ответ рядом с условием. Он сможет проверить свой код на этих примерах до отправки.'
      : 'При отправке решения сервис подставит и эти числа. Так вы проверите, работает ли код на других данных. Выберите особые случаи, например ноль или отрицательные числа.'}</p>
    <input type="hidden" name={name} value={text} />
    <div className="case-row case-columns" aria-hidden="true">{caseColumns.map(label => <span key={label}>{label}</span>)}</div>
    {rows.map((row, i) => <div className="case-row" key={i}>
      {row.map((cell, j) => <input key={j} aria-label={`${title}, строка ${i + 1}, ${caseColumns[j]}`}
        type="text" required pattern="-?[0-9]+" title="Введите целое число, например 5, 0 или -3" autoComplete="off"
        value={cell} onChange={event => {
          const value = event.target.value.trim().replace(/^−/, '-').replaceAll('\t', ' ')
          const next = rows.map(cells => [...cells])
          next[i][j] = value
          save(next)
        }} />)}
      {rows.length > 1 && <button type="button" className="case-remove" aria-label={`Удалить строку ${i + 1} из раздела «${title}»`}
        onClick={() => save(rows.filter((_, index) => index !== i))}>×</button>}
    </div>)}
    <div className="case-footer">
      <button type="button" disabled={rows.length >= limit} onClick={() => save([...rows, ['', '', '']])}>
        {visible ? '+ Добавить пример' : '+ Добавить проверку'}
      </button>
      <span>От 1 до {limit} строк</span>
    </div>
  </section>
}

export function PracticeFields({ values, update }: PracticeEditorProps) {
  const language = values.practiceLanguage as Language
  const field = (name: string) => ({ name, value: String(values[name] ?? ''), onChange: () => {} })
  const empty = !values.question && !values.examples && !values.hiddenTests
  return <>
    {empty && <button type="button" className="secondary-button" onClick={() => update(sumExample)}>
      Заполнить примером «Сумма двух чисел»
    </button>}
    <label>Условие для студента<textarea {...field('question')} rows={3} required placeholder="Что должен делать код? Укажите, какие числа могут встретиться." /></label>
    <label>Язык решения<select {...field('practiceLanguage')}>
      {Object.entries(languageNames).map(([id, name]) => <option key={id} value={id}>{name}</option>)}
    </select></label>
    <label>Код, с которого начнёт студент<textarea {...field('starter_' + language)} className="code-input" spellCheck={false} rows={5} required maxLength={8000} /></label>
    <div className="case-intro">
      <strong>Как проверить решение</strong>
      <p>Укажите два целых числа и верный ответ. Сервис запустит <code>solve(a, b)</code> для каждой строки и сравнит результат с вашим ответом.</p>
      <details><summary>Зачем нужны разные числа?</summary>
        <p>Допустим, задание — сложить два числа. Для 2 и 3 верный ответ 5. Даже код, который всегда возвращает 5, пройдёт этот пример. Добавьте пару −10 и −20 с ответом −30, чтобы такой код не получил зачёт.</p>
      </details>
    </div>
    <CaseEditor name="examples" values={values} update={update} />
    <CaseEditor name="hiddenTests" values={values} update={update} />
    <label className="publish-choice"><input type="checkbox" name="requiredPractice" checked={Boolean(values.requiredPractice)} onChange={() => {}} />
      <span><strong>Обязательно для завершения урока</strong><small>Студент сможет завершить урок, когда отправит решение, которое пройдёт обе проверки.</small></span>
    </label>
  </>
}

type PanelProps = {
  taskId: number; userId: number; question: string; practice: Practice
  preview: boolean; token: string; request: Request
}

export function PracticePanel({ taskId, userId, question, practice, preview, token, request }: PanelProps) {
  const path = '/tasks/' + taskId + '/practice'
  const key = ['education-solution', userId, taskId, practice.language].join(':')
  const [code, setCode] = useState(() => {
    try { return localStorage.getItem(key) ?? practice.starter } catch { return practice.starter }
  })
  const [draft, setDraft] = useState('')
  const [operation, setOperation] = useState<'trial' | 'check' | null>(null)
  const pending = operation !== null
  const [a, setA] = useState(String(practice.examples[0]?.a ?? 2))
  const [b, setB] = useState(String(practice.examples[0]?.b ?? 3))
  const [trial, setTrial] = useState<TrialResult | null>(null)
  const [trialError, setTrialError] = useState('')
  const [error, setError] = useState('')
  const [result, setResult] = useState<(Result & { full: boolean }) | null>(null)
  const summary = result && practiceSummary(result, preview)
  const [history, setHistory] = useState<Entry[] | null>(null)
  const [loadingHistory, setLoadingHistory] = useState(false)

  function clearTrial() {
    setTrial(null)
    setTrialError('')
  }

  function change(value: string) {
    clearTrial()
    setCode(value)
    setResult(null)
    setError('')
    try {
      localStorage.setItem(key, value)
      setDraft('Черновик сохранён в этом браузере')
    } catch { setDraft('Не удалось сохранить черновик. Скопируйте код перед выходом.') }
  }

  async function runTrial() {
    if (pending || !code.trim()) return
    clearTrial()
    setError('')
    try {
      const inputs = trialInputs(a, b)
      setOperation('trial')
      setResult(null)
      setTrial(await request<TrialResult>(path + '/run', token, {
        method: 'POST', body: JSON.stringify({ source: code, ...inputs }),
      }))
    } catch (e) {
      setTrialError(e instanceof Error ? e.message : 'Не удалось запустить код.')
    } finally { setOperation(null) }
  }

  async function check(full: boolean) {
    clearTrial()
    setOperation('check')
    setError('')
    setResult(null)
    try {
      const next = await request<Result>(path, token, { method: 'POST', body: JSON.stringify({ source: code, full }) })
      setResult({ ...next, full })
      if (next.submitted) setHistory(null)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Ошибка проверки')
    } finally { setOperation(null) }
  }

  async function toggleHistory() {
    if (history) { setHistory(null); return }
    setLoadingHistory(true)
    setError('')
    try { setHistory(await request<Entry[]>(path + '/history', token)) }
    catch { setError('Не удалось загрузить историю решений.') }
    finally { setLoadingHistory(false) }
  }

  return <section className="student-block practice">
    <div className="practice-meta"><strong>Практика · {languageNames[practice.language]}</strong>
      <span>{practice.required ? 'Обязательно' : 'Для тренировки'}</span></div>
    <h3>{question}</h3>
    <p>Реализуйте {practice.language === 'JAVA' ? 'статический метод без класса и main' : 'функцию'} <code>solve(a, b)</code>. Верните целое число через <code>return</code>.</p>
    <div className="practice-examples">{practice.examples.map((item, i) => {
      const feedback = result?.examples[i]
      return <div key={i}>
        <code>solve({item.a}, {item.b}) · ожидается {item.expected}</code>
        {feedback && <span>{labels[feedback.status]}{feedback.actual != null && ' · получено ' + feedback.actual}</span>}
      </div>
    })}</div>
    <div className="solution-box">
      <div><span>Ваше решение</span><button type="button" disabled={pending || code === practice.starter} onClick={() => {
        if (window.confirm('Заменить текущий код исходной заготовкой?')) change(practice.starter)
      }}>Вернуть заготовку</button></div>
      <textarea aria-label="Ваше решение" spellCheck={false} autoCapitalize="off" autoCorrect="off" wrap="off"
        value={code} readOnly={pending} maxLength={8000} rows={9} onChange={event => change(event.target.value)}
        onKeyDown={event => {
          if (pending || event.key !== 'Enter' || event.nativeEvent.isComposing) return
          const area = event.currentTarget
          const prefix = code.slice(0, area.selectionStart)
          const line = prefix.slice(prefix.lastIndexOf('\n') + 1)
          const indent = (line.match(/^\s*/)?.[0] ?? '') + (/[{:]\s*$/.test(line) ? '    ' : '')
          const next = prefix + '\n' + indent + code.slice(area.selectionEnd)
          if (next.length > 8000 || !indent) return
          event.preventDefault()
          change(next)
          const position = prefix.length + 1 + indent.length
          requestAnimationFrame(() => area.setSelectionRange(position, position))
        }} />
      <div><span>{draft}</span><span>{code.length} / 8000</span></div>
    </div>
    <form className="trial-box" onSubmit={event => { event.preventDefault(); void runTrial() }}>
      <div className="trial-heading"><strong>Свои числа</strong><small>Без оценки и записи попытки</small></div>
      <div className="trial-controls">
        <label>a<input value={a} readOnly={pending} onChange={event => { setA(event.target.value); clearTrial() }} /></label>
        <label>b<input value={b} readOnly={pending} onChange={event => { setB(event.target.value); clearTrial() }} /></label>
        <button type="submit" className="secondary-button" disabled={pending || !code.trim()}>
          {operation === 'trial' ? 'Выполняется…' : 'Запустить свой пример'}
        </button>
      </div>
      {trialError && <p className="asset-error" role="alert">{trialError}</p>}
      {trial && <div className="trial-output" role="status">
        {trial.status === 'OK'
          ? <div>Результат <code>solve({a.trim()}, {b.trim()}) → <strong>{trial.value}</strong></code></div>
          : <strong className="asset-error">{trial.status === 'INVALID_OUTPUT' ? 'Функция должна вернуть целое число в диапазоне int.' : labels[trial.status]}</strong>}
        {trial.detail && <pre>{trial.detail}</pre>}
        {trial.console && <>
          <div>Вывод в консоль</div>
          <pre>{trial.console}</pre>
          <small>Перед проверкой на примерах или отправкой уберите вывод в консоль.</small>
        </>}
      </div>}
    </form>
    <p className="practice-guide">{preview
      ? 'В предпросмотре можно проверить код на примерах из урока или на всех числах, включая те, которые студент не видит. Попытка не сохранится.'
      : 'На примерах можно тренироваться без записи попытки. При отправке код проверят ещё и на других числах, а результат сохранится.'}</p>
    <div className="practice-actions">
      <button className="secondary-button" disabled={pending || !code.trim()} onClick={() => void check(false)}>Проверить на примерах</button>
      <button className="primary-button" disabled={pending || !code.trim()} onClick={() => void check(true)}>{preview ? 'Проверить на всех данных' : 'Отправить решение'}</button>
      <button className="back-link" disabled={loadingHistory || pending} onClick={() => void toggleHistory()}>{history ? 'Скрыть историю' : preview ? 'Решения студентов' : 'Мои попытки'}</button>
    </div>
    {operation === 'check' && <p role="status">Идёт проверка…</p>}
    {error && <p className="asset-error" role="alert">{error}</p>}
    {result && summary && <div role="status" className={'practice-result ' + (result.verdict === 'ACCEPTED' ? (result.full ? 'pass' : 'examples-only') : '')}>
      <strong>{summary.title ?? labels[result.verdict]}</strong>
      <div>{summary.note}</div>
      {result.examples.find(item => item.detail)?.detail && <pre>{result.examples.find(item => item.detail)?.detail}</pre>}
    </div>}
    {history && (history.length ? history.map(entry => <details key={entry.id}>
      <summary>{preview && entry.author + ' · '}{new Date(entry.time).toLocaleString('ru-RU')} · {labels[entry.verdict]}</summary>
      <pre>{entry.source}</pre>
    </details>) : <p>Отправленных решений пока нет.</p>)}
  </section>
}
