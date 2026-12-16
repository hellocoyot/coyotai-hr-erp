import type { InputHTMLAttributes, ReactNode } from 'react'
import { useId } from 'react'

type FieldProps = InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }

export function Field({ label, error, ...input }: FieldProps) {
  const id = useId()
  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium">
        {label}
      </label>
      <input
        id={id}
        aria-invalid={error ? true : undefined}
        className="rounded-md border border-gray-300 px-3 py-2 text-base focus:outline-2 focus:outline-teal-600"
        {...input}
      />
      {error && <p className="text-sm text-red-700">{error}</p>}
    </div>
  )
}

export function Button({ busy, children }: { busy?: boolean; children: ReactNode }) {
  return (
    <button
      type="submit"
      disabled={busy}
      className="rounded-md bg-teal-700 px-4 py-2 font-medium text-white disabled:opacity-60"
    >
      {children}
    </button>
  )
}
