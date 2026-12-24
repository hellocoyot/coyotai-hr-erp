import type { ReactNode } from 'react'

export type Column<T> = {
  key: string
  /** The heading; also the small label beside the value where the table is too narrow for columns. */
  head: string
  /** Nothing (null) leaves the place empty. */
  cell: (row: T) => ReactNode
  /** Who or what the row is about: first, and across the whole width on a phone. */
  main?: boolean
  /** Takes the whole width on a phone, without its label. */
  full?: boolean
  /** Numbers line up at the end of their column. */
  number?: boolean
}

// The classes are written out so that the style builder finds them. `wide` tables need more room before they get columns.
const LOOK = {
  normal: {
    table: '@2xl:table',
    head: '@2xl:table-header-group',
    body: '@2xl:table-row-group',
    row: 'grid-cols-2 @2xl:table-row',
    cell: '@2xl:table-cell @2xl:px-3 @2xl:py-3 @2xl:first:ps-5 @2xl:last:pe-5 @2xl:before:hidden',
    number: '@2xl:text-end',
    empty: 'hidden',
  },
  wide: {
    table: '@4xl:table',
    head: '@4xl:table-header-group',
    body: '@4xl:table-row-group',
    row: 'grid-cols-3 @4xl:table-row',
    cell: '@4xl:table-cell @4xl:px-3 @4xl:py-3 @4xl:first:ps-5 @4xl:last:pe-5 @4xl:before:hidden',
    number: '@4xl:text-end',
    empty: 'hidden',
  },
}

/** Rows with columns where there is room; on a phone each row is a block with the main thing on top and labelled values below. */
export function DataTable<T>({ label, columns, rows, rowKey, wide, muted }: { label: string; columns: Column<T>[]; rows: T[]; rowKey: (row: T) => string; wide?: boolean; muted?: (row: T) => boolean }) {
  const look = LOOK[wide ? 'wide' : 'normal']
  // The roles are spelled out because a table shown as blocks loses its own.
  return (
    <div className="@container">
      <table role="table" aria-label={label} className={`block w-full text-sm ${look.table}`}>
        <thead role="rowgroup" className={`hidden border-b bg-muted/70 ${look.head}`}>
          <tr role="row">
            {columns.map((c) => (
              <th key={c.key} role="columnheader" scope="col" className={`px-3 py-2.5 text-xs font-semibold whitespace-nowrap text-muted-foreground first:ps-5 last:pe-5 ${c.number ? 'text-end' : 'text-start'}`}>
                {c.head}
              </th>
            ))}
          </tr>
        </thead>
        <tbody role="rowgroup" className={`block divide-y ${look.body}`}>
          {rows.map((row) => (
            <tr
              key={rowKey(row)}
              role="row"
              className={`grid gap-x-4 gap-y-3 px-4 py-4 transition-colors hover:bg-accent/40 @md:grid-cols-4 ${look.row} ${muted?.(row) ? 'text-muted-foreground' : ''}`}
            >
              {columns.map((c) => {
                const content = c.cell(row)
                const empty = content === null || content === undefined || content === false
                return (
                  <td
                    key={c.key}
                    role="cell"
                    data-label={c.main || c.full ? undefined : c.head}
                    className={`min-w-0 align-middle tabular-nums ${look.cell} ${empty ? look.empty : ''} ${
                      c.main || c.full ? 'col-span-full' : 'before:mb-0.5 before:block before:text-xs before:text-muted-foreground before:content-[attr(data-label)]'
                    } ${c.number ? look.number : ''}`}
                  >
                    {content}
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
