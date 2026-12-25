import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { ChevronDown, X } from 'lucide-react'
import { Popover } from 'radix-ui'
import { useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useSettled } from '../../components/useSettled'
import { useCan } from '../tenancy/useCompanies'
import { Avatar } from './Avatar'
import { useTeam } from './useTeam'

type Found = { id: string; name: string; number?: string; job?: string; photoFileId?: string }

type Props = {
  label: string
  /** The chosen person's id; empty for nobody. */
  value: string
  /** The name to show for {@code value}. */
  valueLabel?: string
  /** What choosing nobody means, such as "Everyone" in a filter. */
  emptyLabel?: string
  /** Leaves out people who cannot be chosen here. */
  allow?: (person: components['schemas']['EmployeeSummary']) => boolean
  onChange: (id: string, label: string) => void
}

const SIZE = 20

/** One box to find a person: tap it, type a part of the name or number, and tap the person. */
export function PersonSearch({ label, value, valueLabel, emptyLabel, allow, onChange }: Props) {
  const { t } = useTranslation()
  const id = useId()
  const box = useRef<HTMLDivElement>(null)
  const input = useRef<HTMLInputElement>(null)
  const [open, setOpen] = useState(false)
  /** What is being typed; undefined while the box shows the chosen person. */
  const [typed, setTyped] = useState<string>()
  const [active, setActive] = useState(0)
  const wanted = (typed ?? '').trim()
  const search = useSettled(wanted)
  // A manager without the permission to see employees can still choose from their own team.
  const seesAll = useCan('employee.view')
  const team = useTeam(open && !seesAll)
  const found = useQuery({
    queryKey: ['employees', 'person-search', search],
    enabled: open && seesAll,
    placeholderData: keepPreviousData,
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/employees', { params: { query: { q: search || undefined, size: SIZE } } })
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  const words = wanted.toLowerCase().split(/\s+/)
  const people: Found[] = seesAll
    ? (found.data?.items ?? [])
        .filter((e) => !allow || allow(e))
        .map((e) => ({ id: e.id, name: e.name, number: e.employeeNumber, job: e.designation, photoFileId: e.photoFileId }))
    : (team.data ?? [])
        .filter((e) => words.every((word) => e.name.toLowerCase().includes(word)))
        .map((e) => ({ id: e.id, name: e.name, job: e.designation, photoFileId: e.photoFileId }))
  const source = seesAll ? found : team
  /** The people shown still belong to what was typed before. */
  const late = seesAll && (search !== wanted || found.isPlaceholderData)
  const more = seesAll && !late && (found.data?.total ?? 0) > SIZE

  const show = () => {
    setActive(0)
    setOpen(true)
  }
  const close = () => {
    setOpen(false)
    setTyped(undefined)
  }
  const choose = (person: Found) => {
    onChange(person.id, person.number ? `${person.name} (${person.number})` : person.name)
    close()
  }
  const clear = () => {
    onChange('', '')
    close()
    input.current?.focus()
  }
  const move = (to: number) => {
    setActive(to)
    document.getElementById(`${id}-${people[to]?.id}`)?.scrollIntoView({ block: 'nearest' })
  }
  const keys = (event: React.KeyboardEvent) => {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      if (!open) show()
      else if (people.length > 0) move((active + (event.key === 'ArrowDown' ? 1 : people.length - 1)) % people.length)
    } else if (event.key === 'Enter' && open) {
      event.preventDefault() // Enter chooses here; it must not send the form around the box.
      if (!late && people[active]) choose(people[active])
    } else if (event.key === 'Tab' && open) close()
  }

  return (
    <Popover.Root open={open} onOpenChange={(next) => !next && close()}>
      <div className="flex min-w-0 flex-col gap-1.5">
        <Label htmlFor={id}>{label}</Label>
        <Popover.Anchor asChild>
          <div ref={box} className="relative">
            <Input
              ref={input}
              id={id}
              role="combobox"
              autoComplete="off"
              aria-autocomplete="list"
              aria-expanded={open}
              aria-controls={open ? `${id}-list` : undefined}
              aria-activedescendant={open && people[active] ? `${id}-${people[active].id}` : undefined}
              className={value ? 'pe-16' : 'pe-9'}
              placeholder={open ? t('employees.find.type') : (emptyLabel ?? t('employees.find.type'))}
              value={typed ?? (value ? (valueLabel ?? '') : '')}
              onFocus={(event) => event.target.select()}
              onClick={() => !open && show()}
              onChange={(event) => {
                setTyped(event.target.value)
                show()
                // An emptied box means nobody is chosen any more.
                if (event.target.value === '' && value) onChange('', '')
              }}
              onKeyDown={keys}
            />
            {value && (
              <button type="button" aria-label={t('employees.find.clear', { label })} className="absolute end-8 top-1/2 grid size-8 -translate-y-1/2 place-items-center rounded-md text-muted-foreground hover:text-foreground" onClick={clear}>
                <X aria-hidden className="size-4" />
              </button>
            )}
            <ChevronDown aria-hidden className="pointer-events-none absolute end-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          </div>
        </Popover.Anchor>
      </div>
      {/* Kept beside the box, not at the end of the page, so that it also scrolls inside a side panel. */}
      <Popover.Content
        role="presentation"
        align="start"
        sideOffset={4}
        collisionPadding={8}
        className="z-50 w-(--radix-popover-trigger-width) min-w-64 overflow-hidden rounded-lg border bg-card text-sm shadow-lg"
        onOpenAutoFocus={(event) => event.preventDefault()}
        onCloseAutoFocus={(event) => event.preventDefault()}
        onFocusOutside={(event) => event.preventDefault()} // A menu that closes takes the focus back; what was typed must stay.
        onInteractOutside={(event) => box.current?.contains(event.target as Node) && event.preventDefault()}
      >
        <ul id={`${id}-list`} role="listbox" aria-label={label} className={`max-h-72 overflow-y-auto p-1 empty:hidden ${late ? 'opacity-60' : ''}`}>
          {people.map((person, index) => (
            <li
              key={person.id}
              id={`${id}-${person.id}`}
              role="option"
              aria-selected={person.id === value}
              className={`flex cursor-pointer items-center gap-3 rounded-md px-2.5 py-2 ${index === active ? 'bg-accent' : ''}`}
              onMouseMove={() => index !== active && setActive(index)}
              onMouseDown={(event) => event.preventDefault()} // The box keeps the focus.
              onClick={() => choose(person)}
            >
              <Avatar id={person.id} name={person.name} photoFileId={person.photoFileId} />
              <span className="min-w-0">
                <span className="block font-medium break-words">{person.name}</span>
                <span className="block break-words text-muted-foreground">{[person.number, person.job].filter(Boolean).join(' · ')}</span>
              </span>
            </li>
          ))}
        </ul>
        <p role="status" className="px-3.5 py-2.5 text-muted-foreground empty:hidden">
          {source.isError
            ? t('error.unknown')
            : source.isPending || (late && people.length === 0)
              ? t('app.loading')
              : people.length === 0
                ? t(seesAll ? 'employees.noMatch' : 'employees.find.noTeam')
                : more
                  ? t('employees.find.more', { count: SIZE, total: found.data!.total })
                  : null}
        </p>
      </Popover.Content>
    </Popover.Root>
  )
}
