import { test } from 'node:test'
import assert from 'node:assert/strict'
import { caseRows, encodeRows, formatCases, parseCases, readPractice, practiceSummary, sumExample, trialInputs } from './practice.ts'
import { draftFields } from './draftStorage.ts'

test('trial accepts zero and signed integers, including a pasted minus sign', () => {
  assert.deepEqual(trialInputs(' −10 ', '0'), { a: -10, b: 0 })
  assert.deepEqual(trialInputs('-2147483648', '2147483647'), { a: -2147483648, b: 2147483647 })
})

test('trial rejects missing, fractional and out-of-range numbers before sending', () => {
  for (const bad of ['', ' ', '1.2', '1e3', '2 3', '2147483648', '-2147483649']) {
    assert.throws(() => trialInputs(bad, '2'), /«a»/)
    assert.throws(() => trialInputs('1', bad), /«b»/)
  }
})

test('example success explains which button runs the hidden tests', () => {
  const examples = { verdict: 'ACCEPTED', full: false, submitted: false }
  const preview = practiceSummary(examples, true)
  assert.equal(preview.title, 'Все примеры из урока пройдены')
  assert.match(preview.note, /только примеры из урока.*Проверить на всех данных/)
  assert.match(practiceSummary(examples, false).note, /Отправить решение/)
})

test('full preview and saved submission are distinct even when both pass', () => {
  const full = { verdict: 'ACCEPTED', full: true, submitted: false }
  assert.equal(practiceSummary(full, true).title, 'Решение прошло все проверки')
  assert.match(practiceSummary(full, true).note, /без записи попытки/)
  assert.match(practiceSummary({ ...full, submitted: true }, false).note, /Попытка сохранена/)
  assert.equal(practiceSummary({ ...full, verdict: 'HIDDEN_FAILED' }, true).title, null)
})

test('keeps negative values and zero across editing and saving', () => {
  const cases = [{ a: -2147483648, b: 0, expected: 2147483647 }, { a: 2, b: -2, expected: 0 }]
  const rows = caseRows(formatCases(cases))
  assert.deepEqual(parseCases(encodeRows(rows), 'Примеры', 4), cases)
})

test('adding a row and editing a partial draft keeps every value in its own column', () => {
  const rows = caseRows('2 3 5\n10  5 15')
  assert.deepEqual(rows[1], ['10', '5', '15'])
  rows.push(['', '-', '0'], ['', '', ''])
  assert.deepEqual(caseRows(encodeRows(rows)), rows)
  rows.splice(0, 1)
  assert.deepEqual(caseRows(encodeRows(rows)), rows)
  assert.deepEqual(caseRows(''), [['', '', '']])
})

test('sample lesson separates visible and additional checks and keeps the latter out of drafts', () => {
  const form = new FormData()
  form.set('practiceLanguage', 'JAVA')
  for (const [field, value] of Object.entries(sumExample)) form.set(field, value)
  const task = readPractice(form)
  assert.deepEqual(task.examples, [{ a: 2, b: 3, expected: 5 }])
  assert.deepEqual(task.hidden, [{ a: -10, b: -20, expected: -30 }, { a: -5, b: 5, expected: 0 }])
  assert.deepEqual(draftFields(sumExample), { question: sumExample.question, examples: '2 3 5' })
  form.set('hiddenTests', '2 3 5')
  assert.throws(() => readPractice(form), /Пара чисел \(2, 3\)/)
})

test('rejects empty tests, decimals, missing values and integer overflow', () => {
  for (const bad of ['', '1.1 2 3', '1 2', '1 2 3 4', '0 1 2147483648', '1 2 3\n4 5 6']) {
    assert.throws(() => parseCases(bad, 'Примеры', 1))
  }
})

test('selects only the active language and prevents duplicate hidden inputs', () => {
  const form = new FormData()
  form.set('practiceLanguage', 'PYTHON')
  form.set('starter_PYTHON', 'def solve(a,b):\n    pass')
  form.set('starter_JAVA', 'unused')
  form.set('examples', '1 2 3')
  form.set('hiddenTests', '1 2 4')
  assert.throws(() => readPractice(form))
  form.set('hiddenTests', '0 2 2')
  form.set('requiredPractice', 'on')
  assert.deepEqual(readPractice(form), { language: 'PYTHON', starter: 'def solve(a,b):\n    pass',
    required: true, examples: [{ a: 1, b: 2, expected: 3 }], hidden: [{ a: 0, b: 2, expected: 2 }] })
})
