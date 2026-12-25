import type { LucideIcon } from 'lucide-react'
import { createContext } from 'react'

/** The picture beside the page's title. Set around a page that is opened from a front page such as Setup or Reports. */
export const PageIcon = createContext<LucideIcon | undefined>(undefined)
