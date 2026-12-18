import type { LocationQuery } from 'vue-router'
import type { CampusItem } from '../../api/client'

export function hasFilters(query: LocationQuery) {
  return query.keyword !== undefined || query.campus !== undefined
}

// In cross-board searches an absent boardId must stay absent, even on a post's detail page.
export function plazaQuery(query: LocationQuery, boardId?: number) {
  const { keyword, campus, page } = query
  return {
    boardId: hasFilters(query) ? query.boardId : (boardId ?? query.boardId),
    keyword,
    campus,
    page,
  }
}

export function readFilters({ keyword, campus }: Partial<LocationQuery>, campuses: CampusItem[]) {
  const text = typeof keyword === 'string' ? keyword.trim() : ''
  if (keyword !== undefined && (!text || Array.from(text).length > 100)) {
    return '关键词须为 1–100 个字，不能全为空白。'
  }
  const location = campuses.find((item) => item.code === campus)
  if (campus !== undefined && !location) return '请选择有效的校区。'
  return { ...(text && { keyword: text }), ...(location && { campus: location.code }) }
}
