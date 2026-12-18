import { describe, expect, it } from 'vitest'
import indexHtml from '../index.html?raw'
import manifestText from '../public/manifest.webmanifest?raw'
import worker from '../public/sw.js?raw'

const publicFiles = Object.keys(import.meta.glob('../public/*.png')).map((path) => path.replace('../public', ''))

describe('installable app files', () => {
  const manifest = JSON.parse(manifestText)

  it('has what a phone needs to offer "Add to Home Screen"', () => {
    expect(manifest.name).toBeTruthy()
    expect(manifest.display).toBe('standalone')
    expect(manifest.start_url).toBe('/')
    const sizes = manifest.icons.map((icon: { sizes: string }) => icon.sizes)
    expect(sizes).toContain('192x192')
    expect(sizes).toContain('512x512')
    expect(manifest.icons.some((icon: { purpose: string }) => icon.purpose === 'maskable')).toBe(true)
  })

  it('points only at icon files that exist', () => {
    for (const icon of manifest.icons) expect(publicFiles).toContain(icon.src)
  })

  it('is linked from the page', () => {
    expect(indexHtml).toContain('rel="manifest"')
  })

  it('never stores company data: the service worker skips /api', () => {
    expect(worker).toContain("url.pathname.startsWith('/api/')")
  })
})
