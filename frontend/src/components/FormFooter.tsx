import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Button as PlainButton } from '@/components/ui/button'
import { Button } from './Form'

type Props = {
  /** What went wrong with the last try, in words. */
  problem?: string
  busy?: boolean
  close: () => void
  /** The words on the main button; "Save" when left out. */
  submit?: string
  /** One more button above, such as Preview. */
  children?: ReactNode
}

/** Cancel and Save of a side panel. They stay in sight, however long the form is. */
export function FormFooter({ problem, busy, close, submit, children }: Props) {
  const { t } = useTranslation()
  return (
    <div className="sticky bottom-0 z-10 -mx-5 mt-auto -mb-6 flex flex-col gap-2 border-t bg-background px-5 py-4">
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
      {children}
      <div className="grid grid-cols-2 gap-2">
        <PlainButton type="button" variant="outline" size="lg" onClick={close}>
          {t('setup.cancel')}
        </PlainButton>
        <Button busy={busy}>{submit ?? t('setup.save')}</Button>
      </div>
    </div>
  )
}
