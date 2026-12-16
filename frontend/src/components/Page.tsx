import type { ReactNode } from 'react'

/** Centred, phone-first page with the product name. */
export function Page({ product, title, children }: { product: string; title: string; children: ReactNode }) {
  return (
    <main className="mx-auto flex min-h-svh w-full max-w-sm flex-col justify-center gap-4 p-6">
      <p className="text-center text-lg font-semibold text-teal-700">{product}</p>
      <h1 className="text-center text-2xl font-semibold">{title}</h1>
      {children}
    </main>
  )
}
