import { useCallback, useEffect, useState } from 'react'

type State<T> = { data?: T; error?: string }

export const useLoad = <T,>(load: () => Promise<T>, key: string | number = '') => {
  const [state, setState] = useState<State<T>>({})
  const [version, setVersion] = useState(0)

  useEffect(() => {
    let stale = false
    load().then(
      (data) => !stale && setState({ data }),
      (error: Error) => !stale && setState({ error: error.message }),
    )
    return () => {
      stale = true
    }
    // `load` change à chaque rendu : seuls `key` et `reload` relancent le chargement
  }, [key, version])

  const reload = useCallback(() => setVersion((v) => v + 1), [])
  return { ...state, reload }
}
