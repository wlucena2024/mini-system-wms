import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { slugDaPagina } from './auth/rotaUnidade'
import { App } from './App.tsx'
import { AuthProvider } from './auth/AuthContext'
import { TemaProvider } from './components/TemaProvider'
import { ToastProvider } from './components/Toast'
import './index.css'

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      refetchOnWindowFocus: false,
    },
  },
})

const rootElement = document.getElementById('root')
if (!rootElement) {
  throw new Error('Elemento #root não encontrado')
}

createRoot(rootElement).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter basename={slugDaPagina ? '/' + slugDaPagina : undefined}>
        <AuthProvider>
          <TemaProvider>
            <ToastProvider>
              <App />
            </ToastProvider>
          </TemaProvider>
        </AuthProvider>
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
)
