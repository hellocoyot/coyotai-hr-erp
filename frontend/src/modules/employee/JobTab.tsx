import { Briefcase, CalendarClock, FileSignature, Pencil } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { formatDate } from '../company/format'
import { useCompanySettings } from '../company/useCompanySettings'
import { PersonalTimeCards } from '../attendance/PersonalTimeCards'
import { ShiftCard } from '../attendance/ShiftCard'
import { useModulesOn } from '../tenancy/useCompanies'
import { Details } from './Details'
import { JobForm } from './JobForm'
import type { JobView } from './jobValues'
import { PayCard } from './PayCard'
import { useJob } from './useJob'

/** The Job tab of an employee: today's job, the next change, and the agreed pay. */
export function JobTab({ employeeId, name }: { employeeId: string; name: string }) {
  const { t } = useTranslation()
  const settings = useCompanySettings()
  const [editing, setEditing] = useState(false)
  const hasAttendance = useModulesOn('attendance')
  const job = useJob(employeeId)
  if (job.isPending) {
    return (
      <div role="status" aria-label={t('app.loading')} className="flex flex-col gap-3">
        <Skeleton className="h-40 w-full" />
      </div>
    )
  }
  if (job.isError) return <p role="alert">{t('error.unknown')}</p>

  const dateFormat = settings.data?.dateFormat ?? 'DAY_MONTH_YEAR'
  const date = (value?: string) => (value ? formatDate(value, dateFormat) : undefined)
  const { current, upcoming } = job.data
  type Rows = [string, string | undefined][]
  /** What the person does and where. */
  const place = (j: JobView): Rows => [
    [t('employees.job.designation'), j.designation.name],
    [t('employees.job.department'), j.department.name],
    [t('employees.job.branch'), j.branch.name],
    [t('employees.job.legalEntity'), j.legalEntity.name],
    [t('employees.job.manager'), j.reportingManager?.name],
    [t('employees.job.category'), j.category?.name],
    [t('employees.job.grade'), j.grade?.name],
  ]
  /** How the person is employed. */
  const terms = (j: JobView): Rows => [
    [t('employees.job.employmentType'), j.employmentType.name],
    [t('employees.job.status'), t(`employees.job.statuses.${j.employmentStatus}`)],
    [t('employees.job.probationMonths'), j.probationMonths == null ? undefined : String(j.probationMonths)],
    [t('employees.job.confirmationDate'), date(j.confirmationDate)],
    [t('employees.job.contractEnd'), date(j.contractEndDate)],
    [t('employees.job.noticeDays'), j.noticePeriodDays == null ? undefined : String(j.noticePeriodDays)],
  ]
  const joining: Rows = [[t('employees.job.dateOfJoining'), date(job.data.dateOfJoining)]]
  const change = job.data.canEdit && (
    <Button onClick={() => setEditing(true)}>
      <Pencil />
      {t(current || upcoming ? 'employees.job.change' : 'employees.job.addFirst')}
    </Button>
  )

  return (
    <div className="flex flex-col gap-5">
      {current ? (
        <div className="grid items-start gap-5 lg:grid-cols-2">
          <Details list icon={Briefcase} title={t('employees.job.title')} intro={t('employees.job.since', { date: date(current.validFrom) })} action={change} rows={place(current)} />
          <Details list icon={FileSignature} title={t('employees.job.terms')} intro={t('employees.job.termsAbout')} rows={[...joining, ...terms(current)]} />
        </div>
      ) : (
        <Details
          icon={Briefcase}
          title={t('employees.job.title')}
          intro={upcoming ? t('employees.job.notStarted', { date: date(upcoming.validFrom) }) : t('employees.job.noneHint')}
          action={change}
          rows={joining}
        />
      )}
      {upcoming && (
        <Details icon={CalendarClock} title={t('employees.job.upcoming')} intro={t('employees.job.upcomingFrom', { date: date(upcoming.validFrom) })} rows={[...place(upcoming), ...terms(upcoming)]} />
      )}
      {/* Side by side where there is room; one alone takes the whole width. */}
      <div className="flex flex-wrap gap-5 *:min-w-0 *:flex-[1_1_20rem] empty:hidden">
        {hasAttendance && <ShiftCard employeeId={employeeId} name={name} />}
        {hasAttendance && <PersonalTimeCards employeeId={employeeId} name={name} />}
        <PayCard employeeId={employeeId} hasJob={!!current || !!upcoming} />
      </div>

      <Sheet open={editing} onOpenChange={setEditing}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-md" aria-describedby={undefined}>
          <SheetHeader>
            <SheetTitle>{t('employees.job.changeTitle', { name })}</SheetTitle>
          </SheetHeader>
          {editing && <JobForm employeeId={employeeId} details={job.data} close={() => setEditing(false)} />}
        </SheetContent>
      </Sheet>
    </div>
  )
}
