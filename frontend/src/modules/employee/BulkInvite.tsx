import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Send } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { api, errorCode } from '../../api/client'
import type { components } from '../../api/schema'

export const BULK_LIMIT = 200

type Result = components['schemas']['BulkInviteResult']
type Filters = { q?: string; department?: string; branch?: string; status?: components['schemas']['EmployeeSummary']['status']; signIn?: components['schemas']['EmployeeSummary']['signIn'] }

/**
 * Invite many people to sign in: the ticked ones (their ids), or everyone the list filters show (up to 200). Asks
 * first, then shows what happened to each person.
 */
export function BulkInvite({ people, done }: { people: string[] | { filters: Filters; total: number }; done: () => void }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const ticked = !('filters' in people)
  const count = 'filters' in people ? people.total : people.length
  const [asking, setAsking] = useState(false)
  const [result, setResult] = useState<Result | null>(null)
  const send = useMutation({
    mutationFn: async () => {
      const { data, error, response } = await api.POST('/api/v1/employees/sign-in/bulk-invite', {
        body: 'filters' in people ? { ...people.filters, q: people.filters.q || undefined } : { ids: people },
      })
      if (!data) throw new Error(errorCode(error) || String(response.status))
      return data
    },
    onSuccess: (data) => {
      setResult(data)
      done()
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['employees'] }),
  })

  return (
    <>
      <Button variant={ticked ? 'default' : 'outline'} disabled={count === 0 || send.isPending} onClick={() => setAsking(true)}>
        <Send aria-hidden />
        {t(`employees.signIn.bulk.${ticked ? 'selected' : 'matching'}`, { count })}
      </Button>

      <AlertDialog open={asking} onOpenChange={setAsking}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('employees.signIn.bulk.confirmTitle')}</AlertDialogTitle>
            <AlertDialogDescription>
              {t(`employees.signIn.bulk.${ticked ? 'confirmSelected' : 'confirmMatching'}`, { count, limit: BULK_LIMIT })}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('setup.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => send.mutate()}>{t('employees.signIn.bulk.send')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <Sheet open={result !== null} onOpenChange={(open) => !open && setResult(null)}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md">
          <SheetHeader>
            <SheetTitle>{t('employees.signIn.bulk.resultTitle')}</SheetTitle>
            <SheetDescription>
              {result && t('employees.signIn.bulk.summary', { sent: result.sent, skipped: result.skipped, failed: result.failed })}
            </SheetDescription>
          </SheetHeader>
          {result && (
            <div className="flex flex-col gap-3 px-5 pb-6">
              {result.moreMatched && <p role="status" className="text-sm">{t('employees.signIn.bulk.more', { limit: BULK_LIMIT })}</p>}
              <ul className="divide-y rounded-lg border">
                {result.rows.map((row) => (
                  <li key={row.employeeId} className="flex flex-col gap-0.5 px-3 py-2 text-sm">
                    <span className="font-medium">{row.name ? `${row.name}${row.employeeNumber ? ` (${row.employeeNumber})` : ''}` : t('employees.signIn.bulk.reasons.not-found')}</span>
                    <span className="text-muted-foreground">
                      {t(`employees.signIn.bulk.result.${row.result}`)}
                      {row.reason && row.name ? ` · ${t(`employees.signIn.bulk.reasons.${row.reason}`, t(`error.${row.reason}`, t('employees.signIn.bulk.reasons.failed')))}` : ''}
                    </span>
                  </li>
                ))}
              </ul>
              <Button onClick={() => setResult(null)}>{t('employees.signIn.bulk.close')}</Button>
            </div>
          )}
        </SheetContent>
      </Sheet>
    </>
  )
}
