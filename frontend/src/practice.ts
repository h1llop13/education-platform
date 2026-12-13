export const templates = {
  JAVA: 'static int solve(int a, int b) {\n    // Ваше решение\n    return 0;\n}',
  PYTHON: 'def solve(a, b):\n    # Ваше решение\n    return 0',
  JAVASCRIPT: 'function solve(a, b) {\n    // Ваше решение\n    return 0;\n}',
}
export type Language = keyof typeof templates
export type Example = { a: number; b: number; expected: number }
export type Practice = { language: Language; starter: string; required: boolean; examples: Example[] }
export type Definition = Practice & { hidden: Example[] }
export const languageNames = { JAVA: 'Java 21', PYTHON: 'Python 3', JAVASCRIPT: 'JavaScript' }
export const sumExample = {
  question: 'Верните сумму двух целых чисел a и b. Числа могут быть положительными, отрицательными или равными нулю.',
  examples: '2 3 5',
  hiddenTests: '-10 -20 -30\n-5 5 0',
}
export const caseColumns = ['Число a', 'Число b', 'Верный ответ']

export function trialInputs(first: string, second: string) {
  function integer(raw: string, name: string) {
    const text = raw.trim().replace(/^−/, '-')
    if (!/^-?\d+$/.test(text) || +text < -2147483648 || +text > 2147483647) {
      throw new Error(`Введите в поле «${name}» целое число от −2 147 483 648 до 2 147 483 647.`)
    }
    return Number(text)
  }
  return { a: integer(first, 'a'), b: integer(second, 'b') }
}

// Keep the original two draft fields. Tabs preserve empty cells while editing.
export function caseRows(text: string): string[][] {
  if (!text) return [['', '', '']]
  return text.split('\n').map(line => {
    const cells = line.includes('\t') ? line.split('\t') : line.trim().split(/\s+/)
    return [cells[0] ?? '', cells[1] ?? '', cells.slice(2).join(' ')]
  })
}

export function encodeRows(rows: string[][]) {
  return rows.map(row => row.join(row.every(cell => /^-?\d+$/.test(cell)) ? ' ' : '\t')).join('\n')
}

export function practiceSummary(result: { verdict: string; full: boolean; submitted: boolean }, preview: boolean) {
  if (!result.full) {
    const action = preview ? 'Проверить на всех данных' : 'Отправить решение'
    return {
      title: result.verdict === 'ACCEPTED' ? 'Все примеры из урока пройдены' : null,
      note: `Проверены только примеры из урока. Чтобы проверить код и на других числах, нажмите «${action}».`,
    }
  }
  return {
    title: result.verdict === 'ACCEPTED' ? 'Решение прошло все проверки' : null,
    note: result.submitted ? 'Попытка сохранена.' : 'Полная проверка без записи попытки.',
  }
}

export function formatCases(cases: Example[]) {
  return cases.map(({ a, b, expected }) => [a, b, expected].join(' ')).join('\n')
}

export function parseCases(text: string, label: string, max: number): Example[] {
  const lines = text.trim().split('\n').filter(line => line.trim())
  if (!lines.length || lines.length > max) throw new Error(label + ' — укажите от 1 до ' + max + ' строк.')
  return lines.map((line, i) => {
    const parts = line.trim().split(/\s+/)
    if (parts.length !== 3 || parts.some(p => !/^-?\d+$/.test(p) || +p < -2147483648 || +p > 2147483647)) {
      throw new Error(label + ', строка ' + (i + 1) + ' — введите целые числа от −2 147 483 648 до 2 147 483 647.')
    }
    const [a, b, expected] = parts.map(Number)
    return { a, b, expected }
  })
}

export function readPractice(form: FormData): Definition {
  const language = form.get('practiceLanguage') as Language
  const examples = parseCases(String(form.get('examples') ?? ''), 'Примеры в уроке', 4)
  const hidden = parseCases(String(form.get('hiddenTests') ?? ''), 'Дополнительная проверка', 6)
  const inputs = new Set<string>()
  for (const { a, b } of [...examples, ...hidden]) {
    const key = [a, b].join(', ')
    if (inputs.has(key)) throw new Error(`Пара чисел (${key}) уже есть в задании. Укажите другую пару.`)
    inputs.add(key)
  }
  return { language, examples, hidden, required: form.has('requiredPractice'), starter: String(form.get('starter_' + language) ?? '') }
}
