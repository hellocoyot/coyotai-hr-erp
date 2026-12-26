import { useState } from 'react'
import { useTranslation } from 'react-i18next'

type Props = { title: string; items: { id: string; name: string }[]; chosen: string[]; change: (ids: string[]) => void }

/** A list that opens on a tap (already open when something is chosen), with a tick box for each item. */
export function PickList({ title, items, chosen, change }: Props) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(chosen.length > 0)
  return (
    <details className="rounded-lg border px-3 py-2" open={open} onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary className="cursor-pointer text-sm">
        {title}: <span className="text-muted-foreground">{chosen.length === 0 ? t('fields.all') : t('fields.chosen', { number: chosen.length })}</span>
      </summary>
      <div className="flex flex-col gap-2 pt-3">
        {items.map((i) => (
          <label key={i.id} className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={chosen.includes(i.id)} onChange={(e) => change(e.target.checked ? [...chosen, i.id] : chosen.filter((id) => id !== i.id))} />
            {i.name}
          </label>
        ))}
      </div>
    </details>
  )
}
