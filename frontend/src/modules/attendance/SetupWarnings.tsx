import { useQuery } from '@tanstack/react-query'
import { CircleAlert } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useCan, useModulesOn } from '../tenancy/useCompanies'

type Problem = components['schemas']['AttendanceSetupProblem']

const WHERE: Record<Problem['kind'], string> = {
  NO_SHIFT: '/setup/shifts',
  NO_WEEKLY_OFF: '/setup/branches',
  NO_HOLIDAYS: '/setup/holidays',
  NO_MANAGER: '/people/employees',
}

/** What is still missing for the days to be worked out right, for the people who can set it up. Nothing when all is there. */
export function SetupWarnings() {
  const { t } = useTranslation()
  const canSetUp = useCan('attendance.setup')
  const canLeave = useCan('leave.setup')
  const leaveOn = useModulesOn('leave')
  const canAssign = useCan('attendance.assign')
  const problems = useQuery({
    queryKey: ['attendance', 'setup-check'],
    enabled: canSetUp,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/attendance/setup-check')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const coverage = useQuery({
    queryKey: ['leave', 'coverage'],
    enabled: canSetUp && canLeave && leaveOn,
    queryFn: async () => {
      const { data, response } = await api.GET('/api/v1/leave-policies/coverage')
      if (!data) throw new Error(String(response.status))
      return data
    },
  })
  const names = (p: Problem) =>
    p.count > p.names.length ? t('time.attendance.hr.setup.more', { names: p.names.join(', '), count: p.count - p.names.length }) : p.names.join(', ')
  const lines = (problems.data ?? []).map((p) => ({
    key: `${p.kind}-${p.year ?? ''}`,
    to: p.kind === 'NO_SHIFT' && canAssign ? '/people/attendance?noShift=1' : WHERE[p.kind],
    text: t(`time.attendance.hr.setup.${p.kind}`, { count: p.people ?? p.count, names: names(p), year: p.year }),
  }))
  if (coverage.data && coverage.data.withoutPolicy > 0) {
    lines.push({
      key: 'policy',
      to: '/setup/leave-policies',
      text: t('leave.policy.notCovered', { count: coverage.data.withoutPolicy, all: coverage.data.employees }),
    })
  }
  if (lines.length === 0) return null
  return (
    <section aria-labelledby="setup-warnings" className="flex items-start gap-3 rounded-xl border border-warning/25 bg-warning-soft px-4 py-3.5 sm:px-5">
      <CircleAlert aria-hidden className="mt-0.5 size-5 shrink-0 text-warning" />
      <div className="min-w-0 flex-1">
        <h2 id="setup-warnings" className="font-semibold text-warning">
          {t('time.attendance.hr.setup.title')}
        </h2>
        <p className="text-sm">{t('time.attendance.hr.setup.about')}</p>
        <ul className="mt-2 flex flex-col gap-2 text-sm">
          {lines.map((line) => (
            <li key={line.key} className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-0.5 border-t border-warning/25 pt-2">
              <span className="min-w-0 flex-1 basis-56 break-words">{line.text}</span>
              <Link to={line.to} className="font-medium text-primary underline-offset-4 hover:underline" aria-label={`${t('time.attendance.hr.setup.open')}: ${line.text}`}>
                {t('time.attendance.hr.setup.open')}
              </Link>
            </li>
          ))}
        </ul>
      </div>
    </section>
  )
}
