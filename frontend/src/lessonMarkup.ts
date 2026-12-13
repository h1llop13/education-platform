export type InlinePart = { type: 'text' | 'strong' | 'em' | 'code'; text: string }
export type TextBlock =
  | { type: 'paragraph' | 'quote' | 'code'; text: string }
  | { type: 'heading'; level: number; text: string }
  | { type: 'list'; ordered: boolean; items: string[] }

export function inlineParts(text: string): InlinePart[] {
  const expression = /(\*\*[^*\n]+\*\*|`[^`\n]+`|\*[^*\n]+\*)/g
  const parts: InlinePart[] = []
  let start = 0
  for (const match of text.matchAll(expression)) {
    if (match.index > start) parts.push({ type: 'text', text: text.slice(start, match.index) })
    const token = match[0]
    const strong = token.startsWith('**')
    parts.push({ type: strong ? 'strong' : token.startsWith('`') ? 'code' : 'em', text: token.slice(strong ? 2 : 1, strong ? -2 : -1) })
    start = match.index + token.length
  }
  if (start < text.length) parts.push({ type: 'text', text: text.slice(start) })
  return parts
}

/** A deliberately small text format: no HTML, embedded media or executable links. */
export function parseLessonText(source: string): TextBlock[] {
  const lines = source.replace(/\r\n?/g, '\n').split('\n')
  const blocks: TextBlock[] = []
  let index = 0
  const special = (line: string) => /^(#{1,3}\s|[-*]\s|\d+\.\s|>\s?|```)/.test(line)
  while (index < lines.length) {
    const line = lines[index]
    if (!line.trim()) { index++; continue }
    if (line.startsWith('```')) {
      const code: string[] = []
      index++
      while (index < lines.length && !lines[index].startsWith('```')) code.push(lines[index++])
      if (index < lines.length) index++
      blocks.push({ type: 'code', text: code.join('\n') })
      continue
    }
    const heading = /^(#{1,3})\s+(.+)$/.exec(line)
    if (heading) { blocks.push({ type: 'heading', level: heading[1].length, text: heading[2] }); index++; continue }
    const list = /^(?:([-*])\s+|(\d+)\.\s+)(.+)$/.exec(line)
    if (list) {
      const ordered = Boolean(list[2])
      const pattern = ordered ? /^\d+\.\s+(.+)$/ : /^[-*]\s+(.+)$/
      const items: string[] = []
      while (index < lines.length) {
        const item = pattern.exec(lines[index])
        if (!item) break
        items.push(item[1]); index++
      }
      blocks.push({ type: 'list', ordered, items })
      continue
    }
    if (line.startsWith('>')) {
      const quote: string[] = []
      while (index < lines.length && lines[index].startsWith('>')) quote.push(lines[index++].replace(/^>\s?/, ''))
      blocks.push({ type: 'quote', text: quote.join('\n') })
      continue
    }
    const paragraph = [line]
    index++
    while (index < lines.length && lines[index].trim() && !special(lines[index])) paragraph.push(lines[index++])
    blocks.push({ type: 'paragraph', text: paragraph.join('\n') })
  }
  return blocks
}
