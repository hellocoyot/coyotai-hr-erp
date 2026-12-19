import { useTranslation } from 'react-i18next'
import { Field, TextareaField } from '../../components/Form'
import type { Extra } from './letterValues'

/** The values HR types for one kind of letter, such as the last working day or the purpose. */
export function ExtraFields({
  extras,
  values,
  errors,
  onChange,
}: {
  extras: Extra[]
  values: Record<string, string>
  errors: Record<string, string>
  onChange: (key: string, value: string) => void
}) {
  const { t } = useTranslation()
  return (
    <>
      {extras.map((extra) => {
        const label = `${t(`letters.extra.${extra.key}`)}${extra.required ? ' *' : ''}`
        const common = { label, error: errors[extra.key], value: values[extra.key] ?? '', onChange: (event: { target: { value: string } }) => onChange(extra.key, event.target.value) }
        return extra.date ? <Field key={extra.key} type="date" {...common} /> : <TextareaField key={extra.key} maxLength={1000} {...common} />
      })}
      {extras.length > 0 && <p className="-mt-2 text-xs text-muted-foreground">{t('letters.extraHint')}</p>}
    </>
  )
}
