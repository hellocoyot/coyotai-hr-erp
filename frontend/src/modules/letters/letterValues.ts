import { z } from 'zod'
import type { components } from '../../api/schema'

export type Kind = components['schemas']['LetterTemplateView']['kind']
export type TemplateView = components['schemas']['LetterTemplateView']
export type LetterView = components['schemas']['LetterView']
export type Extra = components['schemas']['Extra']

/** The kinds in the order they are shown. */
export const KINDS: Kind[] = ['APPOINTMENT', 'AGREEMENT', 'EXPERIENCE', 'NOC', 'APPRECIATION']
export const MOST_AT_ONCE = 200

const FIELD = /\{\{\s*([A-Za-z]+\.[A-Za-z]+)\s*}}/g

/** The fields the wording uses, in order, without repeats. */
export function fieldsIn(body: string): string[] {
  return [...new Set([...body.matchAll(FIELD)].map((m) => m[1]))]
}

/** Fields in the wording that the kind does not offer. */
export function unknownFields(body: string, allowed: string[]): string[] {
  return fieldsIn(body).filter((f) => !allowed.includes(f))
}

/** A {{ or }} left over after the real fields are taken out. */
export function hasStrayBraces(body: string): boolean {
  const rest = body.replace(FIELD, '')
  return rest.includes('{{') || rest.includes('}}')
}

/** The characters the PDF fonts can print (English and Western European text). */
export function printable(text: string): boolean {
  return [...text].every((c) => {
    const code = c.codePointAt(0) ?? 0
    return code === 10 || code === 9 || (code >= 0x20 && code <= 0x7e) || (code >= 0xa0 && code <= 0xff) || '‘’“”–—•…€™'.includes(c)
  })
}

/** Puts a field into the text where the cursor is (or over the selection). */
export function insertField(text: string, start: number, end: number, field: string): { text: string; cursor: number } {
  const token = `{{${field}}}`
  return { text: text.slice(0, start) + token + text.slice(end), cursor: start + token.length }
}

/** Why the wording cannot be saved, as a translation key (with the field name), or null. */
export function wordingProblem(name: string, body: string, allowed: string[]): { key: string; field?: string } | null {
  if (!name.trim()) return { key: 'error.letter.name' }
  if (!body.trim()) return { key: 'error.letter.body' }
  const unknown = unknownFields(body, allowed)
  if (unknown.length > 0) return { key: 'error.letter.field', field: unknown[0] }
  if (hasStrayBraces(body)) return { key: 'error.letter.braces' }
  if (!printable(body) || !printable(name)) return { key: 'error.letter.script' }
  return null
}

/** The values HR types when making a letter. Messages are translation keys; the server checks everything again. */
export function buildExtrasSchema(extras: Extra[]) {
  const shape: Record<string, z.ZodType<string>> = {}
  for (const extra of extras) {
    const base = extra.date
      ? z.string().refine((v) => v === '' || /^\d{4}-\d{2}-\d{2}$/.test(v), 'error.letter.extra')
      : z.string().max(1000, 'error.letter.extra').refine(printable, 'error.letter.script')
    shape[extra.key] = extra.required ? base.refine((v) => v.trim() !== '', 'error.letter.extra') : base
  }
  return z.object(shape)
}

/** The values to send: empty ones are left out. */
export function cleanExtras(values: Record<string, string>): Record<string, string> {
  return Object.fromEntries(Object.entries(values).filter(([, v]) => v.trim() !== '').map(([k, v]) => [k, v.trim()]))
}

export const blankExtras = (extras: Extra[]): Record<string, string> => Object.fromEntries(extras.map((e) => [e.key, '']))

/** The code (and the field it is about) of an error answer from the server. */
export function letterError(error: unknown): { code: string; field?: string } {
  const e = error as { code?: string; field?: string } | undefined
  return { code: e?.code ?? 'unknown', field: e?.field }
}
