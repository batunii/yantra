import { describe, expect, it } from 'vitest'
import { imageItemId, pictureOfItem } from './imageItem'
import { decode, encode, parseBlock } from './pageCodec'

describe('imageItemId', () => {
  it('reads an item that is exactly one embed', () => {
    expect(imageItemId('![[image:pic-001]]')).toBe('pic-001')
    expect(imageItemId('![[image:pages/pic-002.png]]')).toBe('pages/pic-002.png')
  })

  it('leaves anything else as text', () => {
    expect(imageItemId('')).toBeNull()
    expect(imageItemId('look ![[image:pic-001]]')).toBeNull()
    expect(imageItemId('![[image:pic-001]] here')).toBeNull()
    expect(imageItemId(' ![[image:pic-001]]')).toBeNull()
    expect(imageItemId('![[image:pic-001]] ')).toBeNull()
    expect(imageItemId('![[image:a]]![[image:b]]')).toBeNull()
    expect(imageItemId('![[ink:pic-001]]')).toBeNull()
    expect(imageItemId('![[image:]]')).toBeNull()
  })
})

describe('pictureOfItem', () => {
  it('finds the picture in bullet and numbered lines, indented or not', () => {
    expect(pictureOfItem(parseBlock('- ![[image:pic-001]]'))).toBe('pic-001')
    expect(pictureOfItem(parseBlock('3. ![[image:pic-002]]'))).toBe('pic-002')
    expect(pictureOfItem(parseBlock('» - ![[image:pic-003]]'))).toBe('pic-003')
  })

  it('is not a standalone picture, a heading, or prose', () => {
    expect(pictureOfItem(parseBlock('![[image:pic-001]]'))).toBeNull()
    expect(pictureOfItem(parseBlock('# ![[image:pic-001]]'))).toBeNull()
    expect(pictureOfItem(parseBlock('- a picture ![[image:pic-001]]'))).toBeNull()
    expect(pictureOfItem(undefined)).toBeNull()
  })

  it('leaves the file byte for byte as it was', () => {
    const text = [
      '---', 'id: p1', 'type: page', 'modified_at: 2026-01-01T00:00:00Z', '---',
      '1. first', '2. ![[image:pic-001]]', '3. third', '» - ![[image:pic-002]]', '',
    ].join('\n')
    const doc = decode(text)
    expect(doc.blocks.map((b) => b.kind)).toEqual(['numbered', 'numbered', 'numbered', 'bullet'])
    expect(encode(doc)).toBe(text)
  })
})
