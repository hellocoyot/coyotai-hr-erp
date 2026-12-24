import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Camera, Pencil } from 'lucide-react'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { api, errorCode } from '../../api/client'
import { Banner } from '../../components/Banner'
import { bannerTitle, onBanner } from '../../components/bannerStyles'
import { PageHeader } from '../../components/PageHeader'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { Avatar } from '../employee/Avatar'
import { BankAccounts } from '../employee/BankAccounts'
import { Details } from '../employee/Details'
import { IdNumbers } from '../employee/IdNumbers'
import { JobTab } from '../employee/JobTab'
import { ChangeRequestForm } from './ChangeRequestForm'
import { useOwnEmployee } from './useOwnEmployee'

const PHOTO_TYPES = 'image/png,image/jpeg,image/webp'

/** Me → My profile: the person's own record. Details are changed by asking HR; the photo is changed directly. */
export function MyProfilePage() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const settings = useCompanySettings()
  const own = useOwnEmployee()
  const [asking, setAsking] = useState(false)
  const photoInput = useRef<HTMLInputElement>(null)
  const options = useQuery({
    queryKey: ['me', 'change-options'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/me/change-options')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['employees'] })
  const upload = useMutation({
    mutationFn: async (file: File) => {
      const data = new FormData()
      data.append('file', file)
      const { error, response } = await api.POST('/api/v1/me/photo', { body: { file: '' }, bodySerializer: () => data })
      if (!response.ok) throw new Error(errorCode(error))
    },
    onSuccess: () => toast.success(t('employees.photo.saved')),
    onError: (error) => toast.error(t(`error.${error.message}`, t('error.unknown'))),
    onSettled: refresh,
  })
  const remove = useMutation({
    mutationFn: async () => {
      const { response } = await api.DELETE('/api/v1/me/photo')
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: () => toast.success(t('employees.photo.removed')),
    onError: () => toast.error(t('error.unknown')),
    onSettled: refresh,
  })

  if (own.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
        <Skeleton className="h-20 w-full" />
        <Skeleton className="h-40 w-full" />
      </div>
    )
  }
  if (own.isError || !own.data) return <p role="alert">{t(own.isError ? 'error.unknown' : 'me.noRecord')}</p>
  const e = own.data
  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const date = (value?: string) => (value ? formatDate(value, dateFormat) : undefined)
  const currentValues = Object.fromEntries((options.data?.fields ?? []).map((f) => [f.field, f.value]))
  const open = options.data?.openRequestId

  return (
    <div className="flex flex-col gap-6">
      <PageHeader title={t('me.profile.title')} description={t('me.profile.about')} />
      <Banner
        picture={<Avatar id={e.id} name={e.name} photoFileId={e.photoFileId} size="lg" />}
        title={<h2 className={bannerTitle}>{e.name}</h2>}
        action={
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" className={onBanner.button} disabled={!!open || options.isPending} onClick={() => setAsking(true)}>
              <Pencil />
              {t('me.profile.change.button')}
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
            <Button variant="ghost" className={onBanner.quiet} disabled={upload.isPending} onClick={() => photoInput.current?.click()}>
              <Camera />
              {t(e.photoFileId ? 'employees.photo.change' : 'employees.photo.upload')}
            </Button>
            {e.photoFileId && (
              <Button variant="ghost" className={onBanner.quiet} disabled={remove.isPending} onClick={() => remove.mutate()}>
                {t('employees.photo.remove')}
              </Button>
            )}
          </div>
        }
      >
        {e.employeeNumber}
      </Banner>
      {open && (
        <p className="rounded-lg bg-warning-soft px-4 py-3.5 text-sm text-warning sm:px-5" data-testid="change-waiting">
          {t('me.profile.change.waiting')}{' '}
          <Link className="font-semibold underline underline-offset-4" to={`/me/requests/${open}`}>
            {t('me.profile.change.open')}
          </Link>
        </p>
      )}

      <h2 className="-mb-1 text-lg font-semibold">{t('me.profile.work')}</h2>
      <JobTab employeeId={e.id} name={e.name} />

      <h2 className="-mb-1 text-lg font-semibold">{t('me.profile.personal')}</h2>
      <div className="grid gap-5 lg:grid-cols-2">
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
      <IdNumbers employeeId={e.id} canEdit={false} />
      <BankAccounts employeeId={e.id} canEdit={false} holderName={e.name} />
      </div>

      <Sheet open={asking} onOpenChange={setAsking}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('me.profile.change.title')}</SheetTitle>
          </SheetHeader>
          {asking && <ChangeRequestForm current={currentValues} close={() => setAsking(false)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}
