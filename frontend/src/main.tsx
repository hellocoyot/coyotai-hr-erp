import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'
import App from './App'
import './i18n'
import './index.css'

// The server's "no" (400 to 499) stays "no": asking again only keeps the loading block on screen for longer.
const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: (failures, error) => !/^4\d\d$/.test(error.message) && failures < 2 } },
})

// Makes the app installable. Only in the real build, so it never gets in the way of development.
if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    void navigator.serviceWorker.register('/sw.js')
  })
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <App />
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
)
