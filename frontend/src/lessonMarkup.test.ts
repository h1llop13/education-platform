import { test } from 'node:test'
import assert from 'node:assert/strict'
import { inlineParts, parseLessonText } from './lessonMarkup.ts'

test('lesson format supports headings, paragraphs, lists, quotes and code', () => {
  assert.deepEqual(parseLessonText('# Заголовок\n\nТекст\nпродолжение\n\n- Один\n- Два\n\n1. Шаг\n\n> Важно\n\n```java\n    return 42;\n```'), [
    { type: 'heading', level: 1, text: 'Заголовок' }, { type: 'paragraph', text: 'Текст\nпродолжение' },
    { type: 'list', ordered: false, items: ['Один', 'Два'] }, { type: 'list', ordered: true, items: ['Шаг'] },
    { type: 'quote', text: 'Важно' }, { type: 'code', text: '    return 42;' },
  ])
})

test('HTML and links remain literal text, including potentially dangerous input', () => {
  const source = '<script>alert(1)</script> [link](javascript:alert(1))'
  assert.deepEqual(parseLessonText(source), [{ type: 'paragraph', text: source }])
  assert.deepEqual(inlineParts(source), [{ type: 'text', text: source }])
})

test('inline formatting preserves surrounding text', () => {
  assert.deepEqual(inlineParts('A **bold** и *italic* с `code`.'), [
    { type: 'text', text: 'A ' }, { type: 'strong', text: 'bold' }, { type: 'text', text: ' и ' },
    { type: 'em', text: 'italic' }, { type: 'text', text: ' с ' }, { type: 'code', text: 'code' }, { type: 'text', text: '.' },
  ])
})

test('incomplete markup and line endings do not lose text or loop', () => {
  assert.deepEqual(parseLessonText('```\r\n  incomplete\r\n'), [{ type: 'code', text: '  incomplete\n' }])
  assert.equal(parseLessonText('# \n- \n>\nend').length > 0, true)
})
