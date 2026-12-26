import { useTranslation } from 'react-i18next'
import { formatDate, type DateFormat } from '../company/format'
import { daysText } from './leaveValues'
import type { YearEnd } from './myLeaveValues'

/** What happens, or happened, to the days left at the end of a leave year: "30 days carried over · 6 days paid out". */
export function YearEndText({ yearEnd: y, format }: { yearEnd: YearEnd; format: DateFormat }) {
  const { t } = useTranslation()
  const parts = [
    y.carried > 0 &&
      (y.carriedUntil
        ? t('leave.end.carriedUntil', { days: daysText(t, y.carried), date: formatDate(y.carriedUntil, format) })
        : t('leave.end.carried', { days: daysText(t, y.carried) })),
    y.carried < 0 && t('leave.end.minus', { days: daysText(t, -y.carried) }),
    y.encashed > 0 && t('leave.end.encashed', { days: daysText(t, y.encashed) }),
    y.lapsed > 0 && t('leave.end.lapsed', { days: daysText(t, y.lapsed) }),
  ].filter(Boolean)
  return <>{parts.length ? parts.join(' · ') : t('leave.end.nothing')}</>
}

/** The year end of one balance, for HR. */
export function YearEndNote({ yearEnd: y, format }: { yearEnd: YearEnd; format: DateFormat }) {
  const { t } = useTranslation()
  return (
    <section className="mx-5 mb-5 rounded-xl border bg-muted/40 p-4 text-sm">
      <h3 className="font-semibold">{t(y.closed ? 'leave.end.closed' : 'leave.end.preview', { date: formatDate(y.yearEnd, format) })}</h3>
      <p className="mt-1">
        <YearEndText yearEnd={y} format={format} />
      </p>
      {y.wish != null && <p className="mt-1 text-muted-foreground">{t('leave.end.wish', { days: daysText(t, y.wish) })}</p>}
      {!y.closed && <p className="mt-1 text-muted-foreground">{t('leave.end.previewAbout')}</p>}
    </section>
  )
}
