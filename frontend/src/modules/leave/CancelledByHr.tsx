import { useTranslation } from 'react-i18next'
import { useCompanySettings } from '../company/useCompanySettings'
import { datesText, type LeaveView } from './myLeaveValues'

/** The days of a leave that HR cancelled, with the reason HR wrote. */
export function CancelledByHr({ request }: { request: LeaveView }) {
  const { t } = useTranslation()
  const format = useCompanySettings().data?.dateFormat ?? 'DAY_MONTH_YEAR'
  return request.cancellations
    .filter((c) => c.byHr)
    .map((c, index) => (
      <p key={index} className="rounded-lg bg-muted px-4 py-3 break-words">
        {t('leave.hr.cancelledByHr', { dates: datesText(t, c, format), reason: c.reason })}
      </p>
    ))
}
