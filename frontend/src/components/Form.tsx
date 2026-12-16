import type { InputHTMLAttributes, ReactNode } from 'react'
import { useId } from 'react'
import { Button as BaseButton } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'

type FieldProps = InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }

export function Field({ label, error, ...input }: FieldProps) {
  const id = useId()
  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={id}>{label}</Label>
      <Input id={id} aria-invalid={error ? true : undefined} {...input} />
      {error && <p className="text-sm text-destructive">{error}</p>}
    </div>
  )
}

/** The submit button of a form. */
export function Button({ busy, children }: { busy?: boolean; children: ReactNode }) {
  return (
    <BaseButton type="submit" size="lg" disabled={busy}>
      {children}
    </BaseButton>
  )
}
