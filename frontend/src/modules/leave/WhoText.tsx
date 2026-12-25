import { useTranslation } from 'react-i18next'
import { useJobChoices } from '../employee/useJobChoices'
import type { Audience } from './leaveValues'

/** Who a policy is for, in one line. */
export function WhoText({ people, heading }: { people: Audience; heading?: boolean }) {
  const { t } = useTranslation()
  const choices = useJobChoices().data
  const names = (ids: string[], items: { id: string; name: string }[] | undefined) => ids.map((id) => items?.find((i) => i.id === id)?.name ?? '…').join(', ')
  const parts = [
    names(people.branchIds, choices?.branches),
    names(people.employmentTypeIds, choices?.employmentTypes),
    names(people.categoryIds, choices?.categories),
    names(people.gradeIds, choices?.grades),
  ].filter(Boolean)
  const text = t('leave.policy.for', { who: parts.length === 0 ? t('leave.policy.everyone') : parts.join(' · ') })
  return heading ? <>{text}</> : <p className="text-sm">{text}</p>
}
