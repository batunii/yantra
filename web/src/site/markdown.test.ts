import { describe, expect, it } from 'vitest'
import { inline, markdown } from './markdown'
import { privacyPage } from './privacyPage'
import source from '../../../docs/PRIVACY.md?raw'

describe('the privacy policy as a page', () => {
  const { title, html } = markdown(source)

  it('takes its title from the first heading', () => {
    expect(title).toBe('Yantra — Privacy Policy')
  })

  it('draws every part of the policy, and leaves no Markdown showing', () => {
    for (const h of ['The short version', 'What is stored, and where', 'Yantra on the web', 'Contact']) {
      expect(html).toContain(`<h2>${h}</h2>`)
    }
    expect(html).toContain('<table>')
    expect(html).toContain('<strong>Yantra collects nothing.</strong>')
    expect(html).toContain('<code>by:yourname</code>')
    expect(html).toContain('<a href="mailto:sai@napkin.ie">sai@napkin.ie</a>')
    expect(html).toContain('<em>Last updated: 30 December 2026</em>')
    const text = html.replace(/<[^>]+>/g, '')
    expect(text).not.toMatch(/\*\*|^#|\| ---/m)
  })

  it('keeps a wrapped list item whole', () => {
    expect(html).toMatch(/<li><strong>Who added a task\.<\/strong> A task you add in a shared workspace records your GitHub username on its line/)
  })

  it('is a page under the site, with links home', () => {
    const page = privacyPage(source, '/yantra/')
    expect(page).toContain('<title>Yantra — Privacy Policy</title>')
    expect(page).toContain('href="/yantra/privacy/site.css"')
    expect(page).toContain('<a class="home" href="/yantra/">')
    expect(page).not.toContain('<script')
  })
})

describe('inline marks', () => {
  it('never lets the source open a tag', () => {
    expect(inline('<script>x</script> & "y"')).toBe('&lt;script&gt;x&lt;/script&gt; &amp; &quot;y&quot;')
  })
  it('leaves code alone', () => {
    expect(inline('`**not bold** <b>`')).toBe('<code>**not bold** &lt;b&gt;</code>')
  })
  it('only links http, https and mail', () => {
    expect(inline('[a](https://x.y/z)')).toBe('<a href="https://x.y/z">a</a>')
    expect(inline('[a](javascript:alert(1))')).toBe('[a](javascript:alert(1))')
  })
  it('does not take an underscore inside a word for emphasis', () => {
    expect(inline('snake_case_name')).toBe('snake_case_name')
  })
})
