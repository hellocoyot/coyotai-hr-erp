import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import { Pager } from '../../components/Pager'
import { formatDate, type DateFormat } from '../company/format'
import { Refused, refusedText } from './leaveValues'
import { YearEndText } from './YearEnd'

const PAGE = 25

/** The year end of everyone I may see, by name: a preview in the last 30 days of the leave year, afterwards the result. */
export function YearEndList({ branchId, departmentId, format }: { branchId: string; departmentId: string; format: DateFormat }) {
  const { t } = useTranslation()
  const [page, setPage] = useState(0)
  const list = useQuery({
    queryKey: ['leave-requests', 'year-ends', branchId, departmentId, page],
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data, error } = await api.GET('/api/v1/leave-year-ends', {
        params: { query: { branchId: branchId || undefined, departmentId: departmentId || undefined, page, size: PAGE } },
      })
      if (!data) throw new Refused(error)
      return data
    },
  })
  return (
    <div className="flex flex-col gap-3 pb-6 text-sm">
      <p className="-mt-3 px-5 text-muted-foreground">{t('leave.end.about')}</p>
      {list.isPending && <Skeleton className="mx-5 h-32" />}
      {list.isError && (
        <p role="alert" className="px-5">
          {refusedText(t, list.error)}
        </p>
      )}
      <ul className="divide-y border-t">
        {list.data?.items.map((person) => (
          <li key={person.employeeId} className="px-5 py-3">
            <Link className="font-semibold underline-offset-4 hover:underline" to={`/people/employees/${person.employeeId}?tab=leave`}>
              {person.employeeName}
            </Link>
            <span className="ms-2 whitespace-nowrap text-muted-foreground">{person.employeeNumber}</span>
            {person.kinds.length === 0 && (
              <p className="text-muted-foreground">
                {person.previewFrom ? t('leave.end.later', { date: formatDate(person.previewFrom, format) }) : t('leave.end.none')}
              </p>
            )}
            {person.kinds.map(({ leaveType, yearEnd }) => (
              <div key={leaveType} className="mt-1.5">
                <p>
                  {leaveType}
                  <span className="ms-2 text-xs text-muted-foreground">
                    {t(yearEnd.closed ? 'leave.end.closed' : 'leave.end.preview', { date: formatDate(yearEnd.yearEnd, format) })}
                  </span>
                </p>
                <p className="text-muted-foreground tabular-nums">
                  <YearEndText yearEnd={yearEnd} format={format} />
                </p>
              </div>
            ))}
          </li>
        ))}
      </ul>
      {list.data && <Pager page={page} pages={Math.ceil(list.data.total / PAGE)} onPage={setPage} />}
    </div>
  )
}
