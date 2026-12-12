import axios from 'axios'

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 10000
})

export const getProducts = () =>
  api.get('/products')

export const getInventory = (productId) =>
  api.get(`/inventory/${productId}`)

export const getFlashSales = () =>
  api.get('/flash-sales')

export const registerUser = (data) =>
  api.post('/users/register', data)

export const loginUser = (data) =>
  api.post('/users/login', data)

export const createOrder = (productId, quantity, token) =>
  api.post('/orders', null, {
    params: { productId, quantity },
    headers: {
      Authorization: `Bearer ${token}`
    }
  })

export const getOrders = (token) =>
  api.get('/orders', {
    headers: {
      Authorization: `Bearer ${token}`
    }
  })
