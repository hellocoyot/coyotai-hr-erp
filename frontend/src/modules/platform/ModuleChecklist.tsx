import { useTranslation } from 'react-i18next'

/** The product's modules as tick boxes. */
export function ModuleChecklist({
  codes,
  selected,
  onChange,
}: {
  codes: string[]
  selected: Set<string>
  onChange: (code: string, on: boolean) => void
}) {
  const { t } = useTranslation()
  return (
    <fieldset className="flex flex-col gap-2 rounded-md border p-3">
      <legend className="px-1 text-sm font-semibold">{t('platform.modules')}</legend>
      <div className="grid gap-2 sm:grid-cols-2">
        {codes.map((code) => (
          <label key={code} className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={selected.has(code)} onChange={(e) => onChange(code, e.target.checked)} />
            {t(`modules.${code}`)}
          </label>
        ))}
      </div>
    </fieldset>
  )
}
