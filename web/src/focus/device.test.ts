import { describe, expect, it } from 'vitest'
import { deviceLabel } from './device'

describe('the name this computer goes by in the focus log', () => {
  it('names the browser and the system', () => {
    expect(deviceLabel('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36')).toBe('Chrome on Mac')
    expect(deviceLabel('Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36 Edg/131.0')).toBe('Edge on Windows')
    expect(deviceLabel('Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0')).toBe('Firefox on Linux')
    expect(deviceLabel('Mozilla/5.0 (Macintosh; Intel Mac OS X 14_2) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Safari/605.1.15')).toBe('Safari on Mac')
  })
  it('says just the browser when the system is unknown', () => {
    expect(deviceLabel('Something Firefox/1.0')).toBe('Firefox')
  })
})

import { parseLine, sessionLine } from './log'

describe('the device field', () => {
  it('is the tenth, read and written back the same, and kept to one line', () => {
    const line = 'd\tn\t1000\t\t0\t\t1\tran_out\t\tGalaxy S24'
    const s = parseLine(line)!
    expect(s.device).toBe('Galaxy S24')
    expect(sessionLine(s)).toBe(line)
    expect(sessionLine({ ...s, device: 'a\tb\n' })).toBe('d\tn\t1000\t\t0\t\t1\tran_out\t\ta b')
    expect(parseLine('d\tn\t1000\t\t0\t\t1\tran_out')!.device).toBeNull()
  })
})
