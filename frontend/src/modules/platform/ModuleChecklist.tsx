import { useTranslation } from 'react-i18next'

/** Every other module needs the employee list, so it cannot be switched off (the server keeps it on too). */
const ALWAYS_ON = 'employees'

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
    <fieldset className="rounded-lg border px-2 pt-1 pb-2">
      <legend className="px-1 text-sm font-semibold">{t('platform.modules')}</legend>
      <div className="grid sm:grid-cols-2">
        {codes.map((code) => (
          <label key={code} className={`flex min-h-10 items-center gap-2.5 rounded-md px-2 py-1.5 text-sm transition-colors ${code === ALWAYS_ON ? 'text-muted-foreground' : 'cursor-pointer hover:bg-accent/60'}`}>
            <input
              type="checkbox"
              className="size-4 shrink-0"
              checked={code === ALWAYS_ON || selected.has(code)}
              disabled={code === ALWAYS_ON}
              onChange={(e) => onChange(code, e.target.checked)}
            />
            {code === ALWAYS_ON ? t('platform.alwaysOn', { name: t(`modules.${code}`) }) : t(`modules.${code}`)}
          </label>
        ))}
      </div>
    </fieldset>
  )
}
