import type { ReactNode } from 'react'
import { Card } from '@/components/ui/card'
import { Logo } from './Logo'

/** Centred card for the pages used before signing in. */
export function Page({ product, title, children }: { product: string; title: string; children: ReactNode }) {
  return (
    <main className="flex min-h-svh flex-col items-center justify-center gap-6 bg-muted p-4">
      <Logo name={product} />
      <Card className="w-full max-w-sm gap-4 p-6">
        <h1 className="text-xl font-semibold">{title}</h1>
        {children}
      </Card>
    </main>
  )
}
