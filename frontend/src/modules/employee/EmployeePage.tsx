import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Camera, HeartPulse, ListPlus, MapPin, Pencil, Phone, UserRound } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { Banner } from '../../components/Banner'
import { bannerTitle, onBanner } from '../../components/bannerStyles'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { Avatar } from './Avatar'
import { BankAccounts } from './BankAccounts'
import { Details } from './Details'
import { EmployeeForm } from './EmployeeForm'
import type { EmployeeView } from './employeeValues'
import { IdNumbers } from './IdNumbers'
import { HistoryTab } from './HistoryTab'
import { JobTab } from './JobTab'
import { DocumentsTab } from './DocumentsTab'
import { EmployeeLettersTab } from '../letters/EmployeeLettersTab'
import { EmployeeLeaveTab } from '../leave/EmployeeLeaveTab'
import { RecordsTab } from './RecordsTab'
import { SignInTab } from './SignInTab'
import { useJob } from './useJob'
import { useCustomFields } from './useCustomFields'
import { useCompanies, useModulesOn } from '../tenancy/useCompanies'
import { OwnRecordNote } from './OwnRecordNote'
import { Tabs } from '../../components/Tabs'

const PHOTO_TYPES = 'image/png,image/jpeg,image/webp'

/** One employee: who they are on the dark band, then everything kept about them behind tabs. */
export function EmployeePage() {
  const { t } = useTranslation()
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const customFields = useCustomFields()
  const job = useJob(id || undefined).data?.current
  const [editing, setEditing] = useState(false)
  const [params, setParams] = useSearchParams()
  const permissions = useCompanies().data?.permissions ?? []
  const hasDocuments = useModulesOn('documents')
  const hasLeave = useModulesOn('leave')
  const hasLetters = useModulesOn('letters')
  const requested = params.get('tab')
  const photoInput = useRef<HTMLInputElement>(null)
  const employee = useQuery({
    queryKey: ['employees', id],
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/employees/{id}', { params: { path: { id } } })
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['employees'] })
  const upload = useMutation({
    mutationFn: async (file: File) => {
      const data = new FormData()
      data.append('file', file)
      const { error, response } = await api.POST('/api/v1/employees/{id}/photo', {
        params: { path: { id } },
        body: { file: '' },
        bodySerializer: () => data,
      })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('employees.photo.saved')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const remove = useMutation({
    mutationFn: async () => {
      const { response } = await api.DELETE('/api/v1/employees/{id}/photo', { params: { path: { id } } })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => toast.success(t('employees.photo.removed')),
    onError: () => toast.error(t('error.unknown')),
    onSettled: refresh,
  })

  if (employee.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
        <Skeleton className="h-20 w-full" />
        <Skeleton className="h-40 w-full" />
      </div>
    )
  }
  if (employee.isError) {
    return (
      <div className="flex flex-col gap-3">
        <BackLink />
        <p role="alert">{t(employee.error.message === '404' ? 'employees.notFound' : 'error.unknown')}</p>
      </div>
    )
  }
  const e: EmployeeView = employee.data
  // History is for the person themself and people with the history permission; Records only for those who manage them.
  const tabs = [
    'personal',
    'job',
    ...(e.own || permissions.includes('employee.history_view') ? ['history'] : []),
    ...(hasLeave && permissions.includes('leave.view') ? ['leave'] : []),
    ...(hasDocuments && (e.own || permissions.includes('employee.documents_view')) ? ['documents'] : []),
    ...(hasLetters && permissions.includes('letters.generate') ? ['letters'] : []),
    ...(permissions.includes('employee.records_manage') ? ['records'] : []),
    ...(permissions.includes('members.manage') || permissions.includes('roles.manage') ? ['access'] : []),
  ]
  const tab = requested && tabs.includes(requested) ? requested : 'personal'
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const date = (value?: string) => (value ? formatDate(value, dateFormat) : undefined)
  const custom = (customFields.data ?? [])
    .filter((f) => f.active || e.customValues[f.id])
    .map((f): [string, string | undefined] => [f.name, shown(f.type, e.customValues[f.id], t)])

  return (
    <div className="flex flex-col gap-5">
      <BackLink />
      <Banner
        picture={<Avatar id={e.id} name={e.name} photoFileId={e.photoFileId} size="lg" />}
        title={<h1 className={bannerTitle}>{e.name}</h1>}
        action={
          e.canEdit && (
            <div className="flex flex-wrap gap-2 max-sm:w-full">
              <Button variant="outline" className={`${onBanner.button} max-sm:w-full`} onClick={() => setEditing(true)}>
                <Pencil aria-hidden />
                {t('employees.edit')}
              </Button>
              <input
                ref={photoInput}
                type="file"
                accept={PHOTO_TYPES}
                className="sr-only"
                aria-label={t('employees.photo.file')}
                onChange={(event) => {
                  const file = event.target.files?.[0]
                  event.target.value = ''
                  if (file) upload.mutate(file)
                }}
              />
              <Button variant="ghost" className={`${onBanner.quiet} max-sm:flex-1`} disabled={upload.isPending} onClick={() => photoInput.current?.click()}>
                <Camera aria-hidden />
                {t(e.photoFileId ? 'employees.photo.change' : 'employees.photo.upload')}
              </Button>
              {e.photoFileId && (
                <Button variant="ghost" className={`${onBanner.quiet} max-sm:flex-1`} disabled={remove.isPending} onClick={() => remove.mutate()}>
                  {t('employees.photo.remove')}
                </Button>
              )}
            </div>
          )
        }
      >
        {job && <p className="text-base font-medium text-white">{[job.designation.name, job.department.name].join(' · ')}</p>}
        <p>
          <span>{e.employeeNumber}</span>
          {[job?.branch.name, e.hasLogin && t('employees.hasLogin')].filter(Boolean).map((text) => ` · ${text}`)}
          {job && job.employmentStatus !== 'ACTIVE' && <Badge variant="warning" className="ms-2">{t(`employees.job.statuses.${job.employmentStatus}`)}</Badge>}
        </p>
      </Banner>
      <OwnRecordNote own={e.own} canEdit={e.canEdit} holdsEdit={permissions.includes('employee.edit')} />

      <Tabs
        label={t('employees.tabs.label')}
        value={tab}
        onChange={(name) => setParams(name === 'personal' ? {} : { tab: name }, { replace: true })}
        items={tabs.map((name) => ({ key: name, label: t(`employees.tabs.${name}`) }))}
      />

      {tab === 'job' && <JobTab employeeId={e.id} name={e.name} />}
      {tab === 'history' && <HistoryTab employeeId={e.id} />}
      {tab === 'leave' && <EmployeeLeaveTab employeeId={e.id} name={e.name} />}
      {tab === 'documents' && <DocumentsTab employeeId={e.id} name={e.name} />}
      {tab === 'letters' && <EmployeeLettersTab employeeId={e.id} name={e.name} />}
      {tab === 'records' && <RecordsTab employeeId={e.id} name={e.name} hidden={e.own && !e.canEdit} />}
      {tab === 'access' && <SignInTab employeeId={e.id} name={e.name} />}
      {tab === 'personal' && (
        <div className="grid items-start gap-5 lg:grid-cols-2">
          <div className="flex min-w-0 flex-col gap-5">
            <Details
              list
              icon={UserRound}
              title={t('employees.sections.basic')}
              rows={[
                [t('employees.dateOfBirth'), date(e.dateOfBirth)],
                [t('employees.gender.label'), t(`employees.gender.${e.gender}`)],
                [t('employees.marital.label'), e.maritalStatus ? t(`employees.marital.${e.maritalStatus}`) : undefined],
                [t('employees.bloodGroup'), e.bloodGroup],
                [t('employees.nationality'), e.nationality],
              ]}
            />
            <Details
              list
              icon={Phone}
              title={t('employees.sections.contact')}
              rows={[
                [t('employees.contactNumber'), e.contactNumber],
                [t('employees.workEmail'), e.workEmail],
                [t('employees.personalEmail'), e.personalEmail],
              ]}
            />
            <Details
              list
              icon={MapPin}
              title={t('employees.sections.addresses')}
              rows={[
                [t('employees.residentialAddress'), e.residentialAddress],
                [t('employees.permanentAddress'), e.permanentAddress],
              ]}
            />
            <Details
              list
              icon={HeartPulse}
              title={t('employees.sections.emergency')}
              rows={[
                [t('employees.emergencyName'), e.emergencyContactName],
                [t('employees.emergencyRelationship'), e.emergencyContactRelationship],
                [t('employees.emergencyPhone'), e.emergencyContactPhone],
              ]}
            />
          </div>
          <div className="flex min-w-0 flex-col gap-5">
            <IdNumbers employeeId={e.id} canEdit={e.canEdit} />
            <BankAccounts employeeId={e.id} canEdit={e.canEdit} holderName={e.name} />
            {custom.length > 0 && <Details list icon={ListPlus} title={t('employees.sections.custom')} rows={custom} />}
          </div>
        </div>
      )}

      <Sheet open={editing} onOpenChange={setEditing}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('employees.changeTitle', { name: e.name })}</SheetTitle>
          </SheetHeader>
          {editing && <EmployeeForm employee={e} close={() => setEditing(false)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}

function BackLink() {
  const { t } = useTranslation()
  return (
    <Link to="/people/employees" className="inline-flex w-fit items-center gap-1.5 text-sm font-medium text-muted-foreground hover:text-foreground">
      <ArrowLeft className="size-4 rtl:rotate-180" />
      {t('employees.back')}
    </Link>
  )
}

function shown(type: string, value: string | undefined, t: (key: string) => string): string | undefined {
  if (!value) return undefined
  return type === 'YES_NO' ? t(value === 'true' ? 'employees.yes' : 'employees.no') : value
}
