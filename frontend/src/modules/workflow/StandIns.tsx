import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field, SelectField } from '../../components/Form'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { usePeople } from './usePeople'

type StandIn = components['schemas']['StandIn']

/** "While I am away, this person may decide what waits for me." */
export function StandIns() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings().data
  const people = usePeople()
  const mine = useQuery({
    queryKey: ['approvals', 'stand-ins'],
    queryFn: async () => (await api.GET('/api/v1/approvals/stand-ins')).data,
  })
  const [person, setPerson] = useState('')
  const [from, setFrom] = useState('')
  const [until, setUntil] = useState('')
  const [problem, setProblem] = useState('')
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['approvals'] })
  const add = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.POST('/api/v1/approvals/stand-ins', {
        body: { personId: person, startsOn: from, endsOn: until },
      })
      if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
    },
    onSuccess: async () => {
      setPerson('')
      setFrom('')
      setUntil('')
      setProblem('')
      toast.success(t('approvals.standIn.added'))
      await refresh()
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.unknown'))),
  })
  const remove = useMutation({
    mutationFn: async (id: string) => {
      await api.DELETE('/api/v1/approvals/stand-ins/{id}', { params: { path: { id } } })
    },
    onSuccess: refresh,
  })
  const day = (iso: string) => formatDate(new Date(`${iso}T00:00:00`), settings?.dateFormat ?? 'DAY_MONTH_YEAR')
  const line = (entry: StandIn, removable: boolean) => (
    <li key={entry.id} className="flex flex-wrap items-center justify-between gap-2 text-sm">
      <span>
        {entry.personName} · {day(entry.startsOn)} – {day(entry.endsOn)}
      </span>
      {removable && (
        <Button variant="ghost" size="sm" disabled={remove.isPending} onClick={() => remove.mutate(entry.id)}>
          {t('approvals.standIn.remove')}
        </Button>
      )}
    </li>
  )

  return (
    <Card className="gap-3 p-5">
      <div>
        <h2 className="text-[1.0625rem] leading-snug font-semibold">{t('approvals.standIn.title')}</h2>
        <p className="text-sm text-muted-foreground">{t('approvals.standIn.about')}</p>
      </div>
      {mine.data && mine.data.given.length > 0 && (
        <ul className="flex flex-col gap-1" aria-label={t('approvals.standIn.given')}>
          {mine.data.given.map((entry) => line(entry, true))}
        </ul>
      )}
      {mine.data && mine.data.received.length > 0 && (
        <div>
          <p className="text-sm font-medium">{t('approvals.standIn.received')}</p>
          <ul className="flex flex-col gap-1">{mine.data.received.map((entry) => line(entry, false))}</ul>
        </div>
      )}
      <form
        noValidate
        className="grid gap-3 sm:grid-cols-3"
        onSubmit={(event) => {
          event.preventDefault()
          add.mutate()
        }}
      >
        <SelectField label={t('approvals.standIn.person')} value={person} onChange={(e) => setPerson(e.target.value)}>
          <option value="">{t('approvals.standIn.choose')}</option>
          {people.data?.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </SelectField>
        <Field label={t('approvals.standIn.from')} type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
        <Field label={t('approvals.standIn.until')} type="date" value={until} onChange={(e) => setUntil(e.target.value)} />
        {problem && (
          <p role="alert" className="text-sm text-destructive sm:col-span-3">
            {problem}
          </p>
        )}
        <Button type="submit" variant="outline" className="w-fit" disabled={add.isPending || !person || !from || !until}>
          {t('approvals.standIn.add')}
        </Button>
      </form>
    </Card>
  )
}
