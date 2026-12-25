import type { Decoration } from '../../api/client'

export interface DecorationTheme {
  code: string
  name: string
  previewPath: string
  accent: string
  surface: string
  border: string
  bannerText: string
}

const THEMES: Readonly<Record<string, DecorationTheme>> = Object.freeze({
  'jiading-lake': {
    code: 'jiading-lake',
    name: '嘉定星湖',
    previewPath: '/decorations/jiading-lake.svg',
    accent: '#1d5a7a',
    surface: '#f4f9fc',
    border: '#b5d2e1',
    bannerText: '#f4fbff',
  },
  'siping-sakura': {
    code: 'siping-sakura',
    name: '四平樱韵',
    previewPath: '/decorations/siping-sakura.svg',
    accent: '#9a4f66',
    surface: '#fffafc',
    border: '#e9c8d3',
    bannerText: '#683144',
  },
  'tongji-gold': {
    code: 'tongji-gold',
    name: '同济金辉',
    previewPath: '/decorations/tongji-gold.svg',
    accent: '#91620d',
    surface: '#fffdf7',
    border: '#e5cd96',
    bannerText: '#5c3c05',
  },
  'wutong-autumn': {
    code: 'wutong-autumn',
    name: '梧桐秋叶',
    previewPath: '/decorations/wutong-autumn.svg',
    accent: '#98551f',
    surface: '#fffbf4',
    border: '#e4c39a',
    bannerText: '#60340f',
  },
})

const SAFE_PREVIEW = /^\/decorations\/[a-z0-9][a-z0-9-]{0,39}\.svg$/

export function safePreviewPath(path: string | null | undefined): string | null {
  return path && SAFE_PREVIEW.test(path) ? path : null
}

export function resolveDecorationTheme(
  code: string | null | undefined,
  catalog: readonly Decoration[] = [],
): DecorationTheme | null {
  if (!code) return null
  const matched = catalog.find((item) => item.code === code)
  const builtin = THEMES[code]
  if (builtin) {
    return {
      ...builtin,
      name: matched?.name ?? builtin.name,
      previewPath: safePreviewPath(matched?.previewPath) ?? builtin.previewPath,
    }
  }
  const preview = safePreviewPath(matched?.previewPath)
  if (!matched || !preview) return null
  return {
    code: matched.code,
    name: matched.name,
    previewPath: preview,
    accent: '#91620d',
    surface: '#fffdf7',
    border: '#e5cd96',
    bannerText: '#5c3c05',
  }
}
