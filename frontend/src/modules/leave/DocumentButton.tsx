import { Paperclip } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { ACCEPT, fileProblem } from '../employee/documentValues'

/** Chooses a certificate; a file that is too big or of another kind is refused at once. */
export function DocumentButton({ label, disabled, choose }: { label: string; disabled?: boolean; choose: (file: File) => void }) {
  const { t } = useTranslation()
  const input = useRef<HTMLInputElement>(null)
  const [problem, setProblem] = useState('')
  return (
    <div className="flex flex-col gap-1">
      <input
        ref={input}
        type="file"
        accept={ACCEPT}
        className="sr-only"
        tabIndex={-1}
        aria-label={t('leave.mine.document')}
        onChange={(event) => {
          const picked = event.target.files?.[0]
          event.target.value = ''
          if (!picked) return
          const found = fileProblem(picked)
          setProblem(found ? t(found) : '')
          if (!found) choose(picked)
        }}
      />
      <Button type="button" variant="outline" disabled={disabled} className="h-auto min-h-10 whitespace-normal" onClick={() => input.current?.click()}>
        <Paperclip aria-hidden />
        <span className="min-w-0 break-all">{label}</span>
      </Button>
      <p className="text-xs text-muted-foreground">{t('leave.mine.documentHint')}</p>
      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}
    </div>
  )
}
