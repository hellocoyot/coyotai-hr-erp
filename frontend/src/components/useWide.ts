import { useSyncExternalStore } from 'react'

// The width where a page has room for a second column beside the menu (Tailwind's "xl").
const query = () => (typeof window.matchMedia === 'function' ? window.matchMedia('(min-width: 80rem)') : undefined)

function follow(changed: () => void) {
  const media = query()
  media?.addEventListener('change', changed)
  return () => media?.removeEventListener('change', changed)
}

/** Whether the window is as wide as a laptop's, for pages that show a side panel there and a sheet on smaller screens. */
export const useWide = () => useSyncExternalStore(follow, () => query()?.matches ?? false)
