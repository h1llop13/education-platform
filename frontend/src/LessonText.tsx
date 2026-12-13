import { useState } from 'react'
import { inlineParts, parseLessonText } from './lessonMarkup'

function InlineText({ text }: { text: string }) {
  return <>{inlineParts(text).map((part, index) => part.type === 'strong' ? <strong key={index}>{part.text}</strong> : part.type === 'em' ? <em key={index}>{part.text}</em> : part.type === 'code' ? <code key={index}>{part.text}</code> : part.text)}</>
}

export function LessonText({ text, formatted }: { text: string; formatted: boolean }) {
  if (!formatted) return <p className="lesson-plain-text">{text}</p>
  return <div className="lesson-rich-text">{parseLessonText(text).map((block, index) => {
    if (block.type === 'code') return <pre key={index}><code>{block.text}</code></pre>
    if (block.type === 'heading') return block.level === 1 ? <h3 key={index}><InlineText text={block.text} /></h3> : block.level === 2 ? <h4 key={index}><InlineText text={block.text} /></h4> : <h5 key={index}><InlineText text={block.text} /></h5>
    if (block.type === 'list') {
      const items = block.items.map((item, itemIndex) => <li key={itemIndex}><InlineText text={item} /></li>)
      return block.ordered ? <ol key={index}>{items}</ol> : <ul key={index}>{items}</ul>
    }
    if (block.type === 'quote') return <blockquote key={index}><InlineText text={block.text} /></blockquote>
    return <p key={index}><InlineText text={block.text} /></p>
  })}</div>
}

export function CodeExample({ code, language }: { code: string; language: string }) {
  const [message, setMessage] = useState('')
  async function copy() {
    try { await navigator.clipboard.writeText(code); setMessage('Скопировано') }
    catch { setMessage('Выделите код и скопируйте вручную') }
  }
  return <section className="student-block code-block"><div><span>КОД</span><small>{language || 'text'}</small><button type="button" className="copy-code" onClick={() => void copy()}>Копировать</button></div><pre><code>{code}</code></pre>{message && <small role="status">{message}</small>}</section>
}
