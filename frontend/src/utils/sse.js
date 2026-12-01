function emitBlock(block, onEvent) {
  let event = 'message'
  const data = []

  for (const line of block.split(/\r?\n/)) {
    if (!line || line.startsWith(':')) continue
    const separator = line.indexOf(':')
    const field = separator === -1 ? line : line.slice(0, separator)
    let value = separator === -1 ? '' : line.slice(separator + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    if (field === 'event') event = value
    if (field === 'data') data.push(value)
  }

  if (data.length > 0) {
    onEvent({ event, data: data.join('\n') })
  }
}

export function createSseParser(onEvent) {
  let buffer = ''

  const drain = () => {
    while (true) {
      const separator = buffer.match(/\r?\n\r?\n/)
      if (!separator || separator.index == null) return
      const block = buffer.slice(0, separator.index)
      buffer = buffer.slice(separator.index + separator[0].length)
      emitBlock(block, onEvent)
    }
  }

  return {
    push(chunk) {
      buffer += chunk
      drain()
    },
    finish() {
      drain()
      if (buffer.trim()) emitBlock(buffer, onEvent)
      buffer = ''
    },
  }
}
