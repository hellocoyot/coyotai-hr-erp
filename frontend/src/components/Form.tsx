import type { InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react'
import { forwardRef, useId } from 'react'
import { Button as BaseButton } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'

/** Same look as the text boxes, for lists and long text. */
export const controlClass =
  'min-h-10 w-full min-w-0 rounded-lg border border-input bg-background px-3 py-2 text-base shadow-xs outline-none transition-[color,box-shadow] focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/25 disabled:cursor-not-allowed disabled:bg-secondary disabled:opacity-70 aria-invalid:border-destructive md:text-sm'

type Common = { label: string; error?: string }

function Wrapper({ id, label, error, children }: Common & { id: string; children: ReactNode }) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <Label htmlFor={id}>{label}</Label>
      {children}
      {error && <p className="text-sm text-destructive">{error}</p>}
    </div>
  )
}

export function Field({ label, error, ...input }: InputHTMLAttributes<HTMLInputElement> & Common) {
  const id = useId()
  return (
    <Wrapper id={id} label={label} error={error}>
      <Input id={id} aria-invalid={error ? true : undefined} {...input} />
    </Wrapper>
  )
}

export const SelectField = forwardRef<HTMLSelectElement, SelectHTMLAttributes<HTMLSelectElement> & Common>(
  function SelectField({ label, error, children, ...select }, ref) {
    const id = useId()
    return (
      <Wrapper id={id} label={label} error={error}>
        <select id={id} ref={ref} aria-invalid={error ? true : undefined} className={controlClass} {...select}>
          {children}
        </select>
      </Wrapper>
    )
  },
)

export const TextareaField = forwardRef<HTMLTextAreaElement, TextareaHTMLAttributes<HTMLTextAreaElement> & Common>(
  function TextareaField({ label, error, ...area }, ref) {
    const id = useId()
    return (
      <Wrapper id={id} label={label} error={error}>
        <textarea id={id} ref={ref} rows={3} aria-invalid={error ? true : undefined} className={controlClass} {...area} />
      </Wrapper>
    )
  },
)

/** A setting that is on or off, with a line that says what it does. */
export function CheckField({ label, hint, ...input }: Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> & { label: string; hint?: string }) {
  return (
    <label className="flex items-start gap-3 rounded-lg border p-3.5 text-sm transition-colors has-checked:border-primary/40 has-checked:bg-accent/40">
      <input type="checkbox" className="mt-0.5" {...input} />
      <span className="min-w-0">
        <span className="font-medium">{label}</span>
        {hint && <span className="mt-0.5 block text-muted-foreground">{hint}</span>}
      </span>
    </label>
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
