import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import { IdCard } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { api, errorCode } from '../../api/client'
import { SectionCard } from '../../components/SectionCard'

/** The countries of the company's legal companies, so each person is offered those countries' ID numbers. */
function useCountries() {
  return useQuery({
    queryKey: ['organization', 'legal-entities', 'countries'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/organization/legal-entities')
      const countries = [...new Set((data?.items ?? []).filter((e) => e.active).map((e) => e.countryCode))]
      return countries.length > 0 ? countries : ['IN']
    },
  })
}

/** Government ID numbers: shown masked unless the person may see them; checked for shape when saved. */
export function IdNumbers({ employeeId, canEdit }: { employeeId: string; canEdit: boolean }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const countries = useCountries()
  const types = useQueries({
    queries: (countries.data ?? []).map((country) => ({
      queryKey: ['employees', 'id-types', country],
      queryFn: async () => (await api.GET('/api/v1/employees/identifier-types', { params: { query: { country } } })).data ?? [],
      staleTime: Infinity,
    })),
  })
  const saved = useQuery({
    queryKey: ['employees', employeeId, 'identifiers'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees/{id}/identifiers', { params: { path: { id: employeeId } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const [editing, setEditing] = useState<string | null>(null)
  const [value, setValue] = useState('')
  const save = useMutation({
    mutationFn: async (type: { countryCode: string; code: string }) => {
      const { data, error, response } = await api.PUT('/api/v1/employees/{id}/identifiers/{country}/{type}', {
        params: { path: { id: employeeId, country: type.countryCode, type: type.code } },
        body: { value },
      })
      if (!response.ok || !data) throw new Error(errorCode(error))
      return data
    },
    onSuccess: async (result) => {
      toast.success(t('employees.ids.saved'))
      if (result.sameAs.length > 0) {
        toast.warning(t('employees.ids.same', { who: result.sameAs.map((s) => `${s.name} (${s.employeeNumber})`).join(', ') }))
      }
      setEditing(null)
      setValue('')
      await queryClient.invalidateQueries({ queryKey: ['employees', employeeId, 'identifiers'] })
    },
  })

  const all = types.flatMap((q) => q.data ?? [])
  const masked = saved.data?.some((s) => s.masked)
  return (
    <SectionCard icon={IdCard} title={t('employees.ids.title')} about={t(masked ? 'employees.ids.maskedAbout' : 'employees.ids.about')} padded={false}>
      {saved.isError && <p role="alert" className="p-4 sm:p-5">{t('error.unknown')}</p>}
      <ul className="divide-y empty:hidden">
        {all.map((type) => {
          const key = `${type.countryCode}/${type.code}`
          const current = saved.data?.find((s) => s.countryCode === type.countryCode && s.typeCode === type.code)
          return (
            <li key={key} className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 sm:px-5">
              <div className="min-w-0">
                <p className="text-sm text-muted-foreground">{type.label}</p>
                <p className="font-mono font-medium break-all">{current ? current.value : <span className="font-sans font-normal text-muted-foreground">{t('employees.ids.none')}</span>}</p>
              </div>
              {canEdit && editing !== key && (
                <Button variant="ghost" size="sm" onClick={() => { setEditing(key); setValue(''); save.reset() }}>
                  {t(current ? 'employees.ids.change' : 'employees.ids.set')}
                </Button>
              )}
              {editing === key && (
                <form
                  noValidate
                  className="flex w-full flex-col gap-2 sm:flex-row"
                  onSubmit={(event) => {
                    event.preventDefault()
                    save.mutate(type)
                  }}
                >
                  <Input aria-label={type.label} placeholder={type.hint} value={value} autoFocus onChange={(e) => setValue(e.target.value)} className="font-mono" />
                  <div className="flex gap-2">
                    <Button type="submit" disabled={save.isPending || value.trim() === ''}>
                      {t('setup.save')}
                    </Button>
                    <Button type="button" variant="outline" onClick={() => setEditing(null)}>
                      {t('setup.cancel')}
                    </Button>
                  </div>
                  {save.isError && (
                    <p role="alert" className="text-sm text-destructive">
                      {t(`error.${save.error.message}`, t('error.check'))}
                    </p>
                  )}
                </form>
              )}
            </li>
          )
        })}
      </ul>
    </SectionCard>
  )
}
