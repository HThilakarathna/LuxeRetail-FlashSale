import { apiClient } from './client'

// Public Catalogue, Inventory & Flash Sales
export const fetchProducts = (signal) => apiClient.get('/products', { signal })
export const fetchProductById = (id, signal) => apiClient.get(`/products/${id}`, { signal })
export const fetchInventoryMap = (signal) => apiClient.get('/inventory', { signal })
export const fetchProductStock = (productId, signal) => apiClient.get(`/inventory/${productId}`, { signal })
export const fetchFlashSales = (signal) => apiClient.get('/flash-sales', { signal })

// Authentication & Customer Profile
export const registerUser = (data) => apiClient.post('/users/register', data)
export const loginUser = (data) => apiClient.post('/users/login', data)
export const fetchCurrentUser = (signal) => apiClient.get('/users/me', { signal })
export const updateCurrentUser = (data) => apiClient.put('/users/me', data)

// Customer Orders
export const createOrder = (productId, quantity) =>
  apiClient.post('/orders', null, { params: { productId, quantity } })

export const fetchOrders = (signal) => apiClient.get('/orders', { signal })
export const fetchOrderById = (orderId, signal) => apiClient.get(`/orders/${orderId}`, { signal })

// Admin Endpoints (JWT ADMIN role enforced on backend)
export const adminCreateProduct = (data) => apiClient.post('/products', data)
export const adminUpdateProduct = (id, data) => apiClient.put(`/products/${id}`, data)
export const adminDeleteProduct = (id) => apiClient.delete(`/products/${id}`)

export const adminUpdateStock = (productId, availableStock) =>
  apiClient.put(`/inventory/${productId}`, { availableStock })
export const adminFetchInventoryDetails = (signal) =>
  apiClient.get('/inventory/admin/details', { signal })

export const adminCreateFlashSaleOffer = (data) => apiClient.post('/flash-sales', data)
export const adminUpdateFlashSaleOffer = (saleId, productId, data) =>
  apiClient.put(`/flash-sales/${saleId}/offers/${productId}`, data)
export const adminDeleteFlashSaleOffer = (saleId, productId) =>
  apiClient.delete(`/flash-sales/${saleId}/offers/${productId}`)

export const adminFetchAllOrders = (signal) => apiClient.get('/orders/admin/all', { signal })
export const adminUpdateOrderStatus = (orderId, status) =>
  apiClient.patch(`/orders/admin/${orderId}/status`, { status })

export const adminFetchAllUsers = (signal) => apiClient.get('/users/admin/all', { signal })
export const adminUpdateUserRole = (userId, role) =>
  apiClient.patch(`/users/admin/${userId}/role`, { role })
