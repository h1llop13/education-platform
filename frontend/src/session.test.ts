import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createSession } from './session.ts'

function setup(send: typeof fetch) {
  const values = new Map([
    ['education_access_token', 'saved'],
    ['education_current_user', 'cached profile'],
    ['education-solution:2:300:JAVA', 'draft'],
  ])
  const session = createSession({
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: key => values.delete(key),
  }, send)
  let expired = 0
  session.subscribeToExpiry(() => { expired++ })
  return { session, values, expirations: () => expired }
}

test('parallel 401 responses clear only the current credentials and prompt once', async () => {
  const { session, values, expirations } = setup(async () => new Response(null, { status: 401 }))
  assert.equal(session.token, 'saved')
  await Promise.all([session.fetch('/auth/me', 'saved'), session.fetch('/files/1/content', 'saved')])
  assert.equal(session.token, null)
  assert.equal(expirations(), 1)
  assert.deepEqual([...values], [['education-solution:2:300:JAVA', 'draft']])
})

test('a late response cannot clear a new login in this tab or another tab', async () => {
  const { session, values, expirations } = setup(async () => new Response(null, { status: 401 }))
  const pending = session.fetch('/practice', 'saved')
  session.start('new')
  await pending
  assert.equal(expirations(), 0)
  assert.equal(session.token, 'new')
  values.set('education_access_token', 'other-tab')
  await session.fetch('/practice', 'new')
  assert.equal(values.get('education_access_token'), 'other-tab')
  assert.equal(expirations(), 1)
})

test('login errors, forbidden access and server errors do not expire the session', async () => {
  const { session, expirations } = setup(async url => new Response(null, { status: Number(url) }))
  await session.fetch('401')
  await session.fetch('403', 'saved')
  await session.fetch('503', 'saved')
  assert.equal(session.token, 'saved')
  assert.equal(expirations(), 0)
})

test('file requests carry the bearer token and leave multipart headers to the browser', async () => {
  const { session } = setup(async (_, options) => {
    const headers = new Headers(options?.headers)
    assert.equal(headers.get('Authorization'), 'Bearer saved')
    assert.equal(headers.has('Content-Type'), false)
    return new Response()
  })
  await session.fetch('/files/1/content', 'saved')
  await session.fetch('/files', 'saved', { method: 'POST', body: new FormData() })
})
