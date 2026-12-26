import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, Upload } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle, SheetTrigger } from '@/components/ui/sheet'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useCan } from '../tenancy/useCompanies'

type Batch = components['schemas']['ImportBatch']

/** The refusal of a whole file, with the columns it was missing when that is the reason. */
class FileRefused extends Error {
  columns?: string
  constructor(code: string, columns?: string) {
    super(code)
    this.columns = columns
  }
}

function Content({ kind, refresh, onDone }: { kind: string; refresh: string[]; onDone: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [batch, setBatch] = useState<Batch | null>(null)
  const [problem, setProblem] = useState('')
  const kinds = useQuery({
    queryKey: ['imports', 'kinds'],
    queryFn: async () => (await api.GET('/api/v1/imports')).data ?? [],
  })
  const definition = kinds.data?.find((k) => k.code === kind)

  const check = useMutation({
    mutationFn: async (file: File) => {
      const data = new FormData()
      data.append('file', file)
      const { data: result, error, response } = await api.POST('/api/v1/imports/{kind}/check', {
        params: { path: { kind } },
        body: { file: '' },
        bodySerializer: () => data,
      })
      if (!response.ok || !result) {
        const body = error as { code?: string; columns?: string } | undefined
        throw new FileRefused(body?.code ?? 'unknown', body?.columns)
      }
      return result
    },
    onSuccess: (result) => {
      setProblem('')
      setBatch(result)
    },
    onError: (error: Error) => {
      setBatch(null)
      setProblem(t(`error.${error.message}`, { defaultValue: t('error.unknown'), columns: (error as FileRefused).columns }))
    },
  })
  const apply = useMutation({
    mutationFn: async (id: string) => {
      const { data, error, response } = await api.POST('/api/v1/imports/batches/{id}/apply', { params: { path: { id } } })
      if (!response.ok || !data) throw new FileRefused((error as { code?: string } | undefined)?.code ?? 'unknown')
      return data
    },
    onSuccess: async (result) => {
      toast.success(t('import.done', { added: result.added ?? 0, skipped: result.skipped ?? 0 }))
      for (const key of refresh) await queryClient.invalidateQueries({ queryKey: [key] })
      await queryClient.invalidateQueries({ queryKey: ['audit'] })
      onDone()
    },
    onError: (error: Error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })

  const word = (code: string) => t(`import.problem.${code}`, code)
  const toAdd = batch ? batch.rows - batch.notes : 0

  return (
    <div className="flex flex-col gap-4 overflow-y-auto px-5 pb-6">
      <ol className="flex list-decimal flex-col gap-3 ps-5 text-sm">
        <li>
          <p>{t('import.step1')}</p>
          <Button asChild variant="outline" size="sm" className="mt-1">
            <a href={`/api/v1/imports/${kind}/template`} download>
              <Download aria-hidden />
              {t('import.template')}
            </a>
          </Button>
          {definition && (
            <ul className="mt-2 flex flex-col gap-1 text-xs text-muted-foreground">
              {definition.columns.map((column) => (
                <li key={column.name}>
                  <strong className="text-foreground">{column.name}</strong>
                  {column.required ? ` (${t('import.needed')})` : ''}: {column.hint}
                </li>
              ))}
            </ul>
          )}
        </li>
        <li>
          <p>{t('import.step2')}</p>
          <input
            ref={input}
            type="file"
            accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            className="sr-only"
            aria-label={t('import.file')}
            onChange={(event) => {
              const file = event.target.files?.[0]
              event.target.value = ''
              if (file) check.mutate(file)
            }}
          />
          <Button type="button" variant="outline" size="sm" className="mt-1" disabled={check.isPending} onClick={() => input.current?.click()}>
            <Upload aria-hidden />
            {check.isPending ? t('import.checking') : t('import.choose')}
          </Button>
          <p className="mt-1 text-xs text-muted-foreground">{t('import.limits')}</p>
        </li>
      </ol>

      {problem && (
        <p role="alert" className="text-sm text-destructive">
          {problem}
        </p>
      )}

      {batch && (
        <section aria-label={t('import.result')} className="flex flex-col gap-3 rounded-lg border bg-background p-3">
          <p className="text-sm font-medium">{t('import.summary', { file: batch.fileName, rows: batch.rows })}</p>
          <div className="flex flex-wrap gap-2">
            <Badge variant={batch.errors > 0 ? 'destructive' : 'default'}>{t('import.errors', { count: batch.errors })}</Badge>
            {batch.notes > 0 && <Badge variant="secondary">{t('import.skipped', { count: batch.notes })}</Badge>}
          </div>
          {batch.issues.length > 0 && (
            <ul className="flex max-h-72 flex-col gap-1 overflow-y-auto text-sm" aria-label={t('import.problems')}>
              {batch.issues.map((issue, index) => (
                <li key={index} className={issue.note ? 'text-muted-foreground' : ''}>
                  {t('import.row', { row: issue.row })}
                  {issue.column ? ` · ${issue.column}` : ''}: {word(issue.code)}
                </li>
              ))}
            </ul>
          )}
          {batch.errors + batch.notes > batch.issues.length && (
            <p className="text-xs text-muted-foreground">{t('import.firstOnly', { count: batch.issues.length })}</p>
          )}
          {batch.canApply ? (
            <Button disabled={apply.isPending || toAdd === 0} onClick={() => apply.mutate(batch.id)}>
              {t('import.apply', { count: toAdd })}
            </Button>
          ) : (
            <p className="text-sm">{t('import.fixAndRetry')}</p>
          )}
        </section>
      )}
    </div>
  )
}

/** "Import from Excel" for a list: download a template, upload, see the problems, apply. */
export function ImportButton({
  kind,
  label,
  button,
  permission = 'organization.edit',
  refresh = ['organization'],
}: {
  kind: string
  label: string
  /** The words on the button, where "Import from Excel" does not say enough. */
  button?: string
  /** What the person needs to be allowed to import this kind. */
  permission?: string
  /** The lists on screen that must reload after an import. */
  refresh?: string[]
}) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  if (!useCan(permission)) return null
  return (
    <Sheet open={open} onOpenChange={setOpen}>
      <SheetTrigger asChild>
        <Button variant="outline">
          <Upload aria-hidden />
          {button ?? t('import.button')}
        </Button>
      </SheetTrigger>
      <SheetContent side="right" className="w-full sm:max-w-lg">
        <SheetHeader>
          <SheetTitle>{t('import.title', { what: label })}</SheetTitle>
          <SheetDescription>{t('import.about')}</SheetDescription>
        </SheetHeader>
        {/* Closing the sheet drops the result, so the next time starts fresh. */}
        {open && <Content kind={kind} refresh={refresh} onDone={() => setOpen(false)} />}
      </SheetContent>
    </Sheet>
  )
}
