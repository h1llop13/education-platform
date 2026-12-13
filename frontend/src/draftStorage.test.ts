import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readDraft, writeDraft, removeDraft, sameValues } from './draftStorage.ts'

function memoryStorage() {
  const values = new Map<string, string>()
  return { getItem: (key: string) => values.get(key) ?? null, setItem: (key: string, value: string) => { values.set(key, value) }, removeItem: (key: string) => { values.delete(key) } }
}

test('draft preserves code whitespace, checkboxes and its original baseline', () => {
  const storage = memoryStorage()
  const values = { code: '\n    return 42;\n', isPublished: true }
  const base = { code: '', isPublished: false }
  assert.equal(writeDraft('teacher:1:lesson:1', values, base, storage), true)
  assert.deepEqual(readDraft('teacher:1:lesson:1', storage), { version: 1, values, base })
  assert.equal(readDraft('teacher:2:lesson:1', storage), null)
  assert.equal(readDraft('teacher:1:lesson:2', storage), null)
})

test('damaged or obsolete drafts do not break the editor', () => {
  const storage = memoryStorage()
  for (const raw of ['invalid json', 'null', '{"version":1,"values":{"text":42},"base":{}}', '{"version":2,"values":{},"base":{}}']) {
    storage.setItem('draft', raw)
    assert.equal(readDraft('draft', storage), null)
  }
})

test('storage failure is reported without throwing and saved drafts can be removed', () => {
  const storage = memoryStorage()
  writeDraft('draft', { text: 'Урок' }, { text: '' }, storage)
  removeDraft('draft', storage)
  assert.equal(readDraft('draft', storage), null)
  assert.equal(writeDraft('draft', {}, {}, { ...storage, setItem() { throw new Error('quota') } }), false)
})

test('dirty detection ignores key order but detects changed and missing values', () => {
  assert.equal(sameValues({ a: '1', b: false }, { b: false, a: '1' }), true)
  assert.equal(sameValues({ text: '' }, {}), false)
  assert.equal(sameValues({ published: false }, { published: true }), false)
})

test('teacher secrets stay out of both draft and baseline on shared devices', () => {
  const storage = memoryStorage()
  const fields = { correctAnswer: 'secret', hiddenTests: 'private tests', question: 'Sum' }
  writeDraft('teacher', fields, fields, storage)
  assert.doesNotMatch(storage.getItem('teacher')!, /secret|private tests/)
  assert.deepEqual(readDraft('teacher', storage)?.values, { question: 'Sum' })
})
