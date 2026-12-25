import { useEffect, useState } from 'react'

/** The value once it has stopped changing for a moment, so that a search asks the server after a word and not after every letter. */
export function useSettled<T>(value: T, wait = 300) {
  const [settled, setSettled] = useState(value)
  useEffect(() => {
    const timer = setTimeout(() => setSettled(value), wait)
    return () => clearTimeout(timer)
  }, [value, wait])
  return settled
}
