import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Pencil } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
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
import { RecordsTab } from './RecordsTab'
import { SignInTab } from './SignInTab'
import { useCustomFields } from './useCustomFields'
import { useCompanies, useModulesOn } from '../tenancy/useCompanies'
import { OwnRecordNote } from './OwnRecordNote'

const PHOTO_TYPES = 'image/png,image/jpeg,image/webp'

/** One employee: a Personal tab and a Job tab. */
export function EmployeePage() {
  const { t } = useTranslation()
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const customFields = useCustomFields()
  const [editing, setEditing] = useState(false)
  const [params, setParams] = useSearchParams()
  const permissions = useCompanies().data?.permissions ?? []
  const hasDocuments = useModulesOn('documents')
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
      <header className="flex flex-col gap-4">
        <div className="flex items-center gap-4">
          <Avatar id={e.id} name={e.name} photoFileId={e.photoFileId} size="lg" />
          <div className="min-w-0 flex-1">
            <h1 className="text-2xl font-semibold tracking-tight break-words">{e.name}</h1>
            <p className="text-sm text-muted-foreground">{e.employeeNumber}</p>
            {e.hasLogin && <p className="text-sm text-muted-foreground">{t('employees.hasLogin')}</p>}
          </div>
        </div>
        <OwnRecordNote own={e.own} canEdit={e.canEdit} holdsEdit={permissions.includes('employee.edit')} />
        {e.canEdit && (
          <div className="flex flex-wrap gap-2">
            <Button onClick={() => setEditing(true)}>
              <Pencil />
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
            <Button variant="outline" disabled={upload.isPending} onClick={() => photoInput.current?.click()}>
              {t(e.photoFileId ? 'employees.photo.change' : 'employees.photo.upload')}
            </Button>
            {e.photoFileId && (
              <Button variant="ghost" disabled={remove.isPending} onClick={() => remove.mutate()}>
                {t('employees.photo.remove')}
              </Button>
            )}
          </div>
        )}
      </header>

      <div role="tablist" aria-label={t('employees.tabs.label')} className="flex gap-1 overflow-x-auto border-b">
        {tabs.map((name) => (
          <button
            key={name}
            role="tab"
            type="button"
            aria-selected={tab === name}
            className={`-mb-px shrink-0 border-b-2 px-4 py-2 text-sm font-medium whitespace-nowrap ${tab === name ? 'border-primary text-foreground' : 'border-transparent text-muted-foreground hover:text-foreground'}`}
            onClick={() => setParams(name === 'personal' ? {} : { tab: name }, { replace: true })}
          >
            {t(`employees.tabs.${name}`)}
          </button>
        ))}
      </div>

      {tab === 'job' && <JobTab employeeId={e.id} name={e.name} />}
      {tab === 'history' && <HistoryTab employeeId={e.id} />}
      {tab === 'documents' && <DocumentsTab employeeId={e.id} name={e.name} />}
      {tab === 'letters' && <EmployeeLettersTab employeeId={e.id} name={e.name} />}
      {tab === 'records' && <RecordsTab employeeId={e.id} name={e.name} />}
      {tab === 'access' && <SignInTab employeeId={e.id} name={e.name} />}
      {tab === 'personal' && (
        <>
      <Details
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
        title={t('employees.sections.contact')}
        rows={[
          [t('employees.contactNumber'), e.contactNumber],
          [t('employees.workEmail'), e.workEmail],
          [t('employees.personalEmail'), e.personalEmail],
        ]}
      />
      <Details
        title={t('employees.sections.addresses')}
        rows={[
          [t('employees.residentialAddress'), e.residentialAddress],
          [t('employees.permanentAddress'), e.permanentAddress],
        ]}
      />
      <Details
        title={t('employees.sections.emergency')}
        rows={[
          [t('employees.emergencyName'), e.emergencyContactName],
          [t('employees.emergencyRelationship'), e.emergencyContactRelationship],
          [t('employees.emergencyPhone'), e.emergencyContactPhone],
        ]}
      />
      {custom.length > 0 && <Details title={t('employees.sections.custom')} rows={custom} />}
      <IdNumbers employeeId={e.id} canEdit={e.canEdit} />
      <BankAccounts employeeId={e.id} canEdit={e.canEdit} holderName={e.name} />
        </>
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
    <Link to="/people/employees" className="inline-flex w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
      <ArrowLeft className="size-4 rtl:rotate-180" />
      {t('employees.back')}
    </Link>
  )
}

function shown(type: string, value: string | undefined, t: (key: string) => string): string | undefined {
  if (!value) return undefined
  return type === 'YES_NO' ? t(value === 'true' ? 'employees.yes' : 'employees.no') : value
}
