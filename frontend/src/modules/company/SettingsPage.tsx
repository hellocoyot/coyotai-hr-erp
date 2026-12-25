import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Building2, CalendarClock, Hash, ImageIcon, type LucideIcon } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field, SelectField } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { SaveBar, SectionCard } from '../../components/SectionCard'
import { useCan } from '../tenancy/useCompanies'
import { type DateFormat, formatDate, formatTime, type TimeFormat } from './format'
import { useCompanySettings } from './useCompanySettings'

type Settings = components['schemas']['CompanySettingsView']
type WeekStart = Settings['weekStartsOn']

const DATE_FORMATS: DateFormat[] = ['DAY_MONTH_YEAR', 'MONTH_DAY_YEAR', 'YEAR_MONTH_DAY', 'DAY_MONTH_NAME_YEAR']
const TIME_FORMATS: TimeFormat[] = ['H12', 'H24']
const WEEK_STARTS: WeekStart[] = ['MONDAY', 'SUNDAY', 'SATURDAY']
// A fixed day, so each choice shows the same example every time the page is drawn.
const SAMPLE_DAY = new Date(2026, 11, 17)

function Section({ icon, title, about, children }: { icon: LucideIcon; title: string; about: string; children: React.ReactNode }) {
  return (
    <SectionCard icon={icon} title={title} about={about}>
      <div className="grid gap-4 sm:grid-cols-2">{children}</div>
    </SectionCard>
  )
}

function Form({ settings, canEdit }: { settings: Settings; canEdit: boolean }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [values, setValues] = useState({
    displayName: settings.displayName ?? '',
    contactEmail: settings.contactEmail ?? '',
    phone: settings.phone ?? '',
    website: settings.website ?? '',
    dateFormat: settings.dateFormat as DateFormat,
    timeFormat: settings.timeFormat as TimeFormat,
    language: settings.language,
    weekStartsOn: settings.weekStartsOn,
    employeeIdPrefix: settings.employeeIdPrefix,
    employeeIdDigits: String(settings.employeeIdDigits),
  })
  const set = <K extends keyof typeof values>(key: K, value: (typeof values)[K]) =>
    setValues((previous) => ({ ...previous, [key]: value }))
  const [problem, setProblem] = useState('')

  const save = useMutation({
    mutationFn: async () => {
      const { error, response } = await api.PUT('/api/v1/company/settings', {
        body: { ...values, employeeIdDigits: Number(values.employeeIdDigits), version: settings.version },
      })
      if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'check')
    },
    onSuccess: async () => {
      setProblem('')
      toast.success(t('company.saved'))
      await queryClient.invalidateQueries({ queryKey: ['company-settings'] })
      await queryClient.invalidateQueries({ queryKey: ['company-checklist'] })
    },
    onError: (error) => setProblem(t(`error.${error.message}`, t('error.check'))),
  })

  const digits = Math.min(8, Math.max(3, Number(values.employeeIdDigits) || 4))
  const example = (number: number) => {
    const padded = String(number).padStart(digits, '0')
    return values.employeeIdPrefix ? `${values.employeeIdPrefix.toUpperCase()}-${padded}` : padded
  }
  const bare = !canEdit

  return (
    <form
      noValidate
      className="flex flex-col gap-5"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <fieldset disabled={bare} className="flex flex-col gap-5">
        <Section icon={Building2} title={t('company.profile')} about={t('company.profileAbout')}>
          <Field
            label={t('company.displayName')}
            value={values.displayName}
            onChange={(e) => set('displayName', e.target.value)}
          />
          <Field
            label={t('company.contactEmail')}
            type="email"
            value={values.contactEmail}
            onChange={(e) => set('contactEmail', e.target.value)}
          />
          <Field label={t('company.phone')} value={values.phone} onChange={(e) => set('phone', e.target.value)} />
          <Field label={t('company.website')} value={values.website} onChange={(e) => set('website', e.target.value)} />
        </Section>

        <Section icon={CalendarClock} title={t('company.display')} about={t('company.displayAbout')}>
          <SelectField
            label={t('company.dateFormat')}
            value={values.dateFormat}
            onChange={(e) => set('dateFormat', e.target.value as DateFormat)}
          >
            {DATE_FORMATS.map((format) => (
              <option key={format} value={format}>
                {formatDate(SAMPLE_DAY, format)}
              </option>
            ))}
          </SelectField>
          <SelectField
            label={t('company.timeFormat')}
            value={values.timeFormat}
            onChange={(e) => set('timeFormat', e.target.value as TimeFormat)}
          >
            {TIME_FORMATS.map((format) => (
              <option key={format} value={format}>
                {t(`company.timeFormats.${format}`)} ({formatTime(new Date(2026, 0, 1, 15, 30), format)})
              </option>
            ))}
          </SelectField>
          <SelectField
            label={t('company.language')}
            value={values.language}
            onChange={(e) => set('language', e.target.value)}
          >
            {settings.languages.map((code) => (
              <option key={code} value={code}>
                {t(`company.languages.${code}`)}
              </option>
            ))}
          </SelectField>
          <SelectField
            label={t('company.weekStart')}
            value={values.weekStartsOn}
            onChange={(e) => set('weekStartsOn', e.target.value as WeekStart)}
          >
            {WEEK_STARTS.map((day) => (
              <option key={day} value={day}>
                {t(`company.days.${day}`)}
              </option>
            ))}
          </SelectField>
        </Section>

        <Section icon={Hash} title={t('company.employeeNumbers')} about={t('company.employeeNumbersAbout')}>
          <Field
            label={t('company.prefix')}
            maxLength={10}
            value={values.employeeIdPrefix}
            onChange={(e) => set('employeeIdPrefix', e.target.value.replace(/[^A-Za-z0-9]/g, ''))}
          />
          <SelectField
            label={t('company.digits')}
            value={values.employeeIdDigits}
            onChange={(e) => set('employeeIdDigits', e.target.value)}
          >
            {[3, 4, 5, 6, 7, 8].map((count) => (
              <option key={count} value={count}>
                {count}
              </option>
            ))}
          </SelectField>
          <p className="rounded-lg bg-accent/60 px-3.5 py-2.5 text-sm sm:col-span-2">
            {t('company.example')} <strong>{example(1)}</strong>, <strong>{example(2)}</strong>, <strong>{example(42)}</strong>
          </p>
        </Section>
      </fieldset>

      {canEdit ? (
        <SaveBar problem={problem}>
          <Button busy={save.isPending}>{t('setup.save')}</Button>
        </SaveBar>
      ) : (
        <p className="text-sm text-muted-foreground">{t('company.readOnly')}</p>
      )}
    </form>
  )
}

const LOGO_TYPES = 'image/png,image/jpeg,image/webp'

function LogoCard({ logoId, canEdit }: { logoId?: string; canEdit: boolean }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['company-settings'] })
  const upload = useMutation({
    mutationFn: async (file: File) => {
      const data = new FormData()
      data.append('file', file)
      const { error, response } = await api.POST('/api/v1/company/logo', {
        body: { file: '' },
        bodySerializer: () => data,
      })
      if (!response.ok) throw new Error((error as { code?: string } | undefined)?.code ?? 'unknown')
    },
    onSuccess: async () => {
      toast.success(t('company.logoSaved'))
      await refresh()
    },
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
  })
  const remove = useMutation({
    mutationFn: async () => {
      const { response } = await api.DELETE('/api/v1/company/logo')
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: async () => {
      toast.success(t('company.logoRemoved'))
      await refresh()
    },
    onError: () => toast.error(t('error.unknown')),
  })
  return (
    <SectionCard icon={ImageIcon} title={t('company.logo')} about={t('company.logoAbout')}>
      <div className="flex flex-wrap items-center gap-x-5 gap-y-4">
        <div className="grid h-20 w-48 place-items-center rounded-lg border border-dashed border-input bg-muted/60 p-2.5">
          {logoId ? (
            <img src={`/api/v1/company/logo?v=${logoId}`} alt={t('company.logoAlt')} className="max-h-full max-w-full object-contain" />
          ) : (
            <span className="text-xs text-muted-foreground">{t('company.noLogo')}</span>
          )}
        </div>
        {canEdit && (
          <div className="flex min-w-0 flex-1 basis-60 flex-wrap gap-2">
            <input
              ref={input}
              type="file"
              accept={LOGO_TYPES}
              className="sr-only"
              aria-label={t('company.logoFile')}
              onChange={(event) => {
                const file = event.target.files?.[0]
                event.target.value = ''
                if (file) upload.mutate(file)
              }}
            />
            <PlainButton type="button" variant="outline" disabled={upload.isPending} onClick={() => input.current?.click()}>
              {logoId ? t('company.logoChange') : t('company.logoUpload')}
            </PlainButton>
            {logoId && (
              <PlainButton type="button" variant="ghost" disabled={remove.isPending} onClick={() => remove.mutate()}>
                {t('company.logoRemove')}
              </PlainButton>
            )}
            <p className="basis-full text-xs text-muted-foreground">{t('company.logoRules')}</p>
          </div>
        )}
      </div>
    </SectionCard>
  )
}

function ShowChecklistAgain() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const show = useMutation({
    mutationFn: async () => {
      const { response } = await api.POST('/api/v1/company/checklist/hidden', { body: { hidden: false } })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: async () => {
      toast.success(t('company.checklistShown'))
      await queryClient.invalidateQueries({ queryKey: ['company-checklist'] })
    },
    onError: () => toast.error(t('error.unknown')),
  })
  return (
    <PlainButton variant="outline" className="h-auto min-h-9 max-w-full self-start text-start whitespace-normal" disabled={show.isPending} onClick={() => show.mutate()}>
      {t('company.showChecklist')}
    </PlainButton>
  )
}

export function SettingsPage() {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const canEdit = useCan('organization.edit')

  return (
    <>
      <PageHeader title={t('company.title')} description={t('company.about')} />
      {settings.isPending && <Skeleton className="h-64 w-full" />}
      {settings.isError && <p role="alert">{t('error.unknown')}</p>}
      {/* A new key after a save loads the fresh version number into the form. */}
      {settings.isSuccess && <LogoCard logoId={settings.data.logoId} canEdit={canEdit} />}
      {settings.isSuccess && <Form key={settings.data.version ?? 'new'} settings={settings.data} canEdit={canEdit} />}
      {canEdit && <ShowChecklistAgain />}
    </>
  )
}
