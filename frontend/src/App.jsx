import { useCallback, useEffect, useMemo, useRef, useState } from 'react';

const ORDER_API = '';
const INVENTORY_API = '';

async function request(url, options = {}, accessToken) {
  const response = await fetch(url, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
      ...options.headers,
    },
  });
  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    try {
      const body = await response.json();
      message = body.detail || body.message || body.error || message;
    } catch {
      // Retain the HTTP status message when the server does not return JSON.
    }
    const error = new Error(message);
    error.status = response.status;
    throw error;
  }
  if (response.status === 204) return null;
  return response.json();
}

const formatDate = (value) => value
  ? new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))
  : '—';
const number = (value) => new Intl.NumberFormat().format(value || 0);
const currency = (value) => new Intl.NumberFormat(undefined, { style: 'currency', currency: 'USD' }).format(value || 0);
const stockStatus = (product) => product.stockStatus
  || (product.quantityOnHand === 0 ? 'OUT_OF_STOCK' : product.quantityOnHand <= 10 ? 'LOW_STOCK' : 'IN_STOCK');

function Icon({ name, size = 19 }) {
  const common = { width: size, height: size, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 1.8, strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': true };
  const paths = {
    grid: <><rect x="3" y="3" width="7" height="7" rx="1.5" /><rect x="14" y="3" width="7" height="7" rx="1.5" /><rect x="3" y="14" width="7" height="7" rx="1.5" /><rect x="14" y="14" width="7" height="7" rx="1.5" /></>,
    box: <><path d="m12 3 9 5-9 5-9-5 9-5Z" /><path d="m3 8 9 5 9-5M3 8v9l9 5 9-5V8M12 13v9" /></>,
    orders: <><path d="M8 4h11a2 2 0 0 1 2 2v14H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2" /><path d="M8 2v4M8 10h9M8 14h9M8 18h5" /></>,
    activity: <><path d="M3 12h4l3-8 4 16 3-8h4" /></>,
    plus: <><path d="M12 5v14M5 12h14" /></>,
    search: <><circle cx="11" cy="11" r="7" /><path d="m20 20-4-4" /></>,
    arrow: <><path d="M5 12h14M13 6l6 6-6 6" /></>,
    trend: <><path d="m3 17 6-6 4 4 8-8" /><path d="M15 7h6v6" /></>,
    alert: <><path d="m10.3 3.9-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.7-3l-8-14a2 2 0 0 0-3.4 0Z" /><path d="M12 9v4m0 4h.01" /></>,
    refresh: <><path d="M20 7v5h-5M4 17v-5h5" /><path d="M5.6 9a7 7 0 0 1 11.6-2L20 12M4 12l2.8 5a7 7 0 0 0 11.6-2" /></>,
    chevron: <path d="m9 18 6-6-6-6" />,
    edit: <><path d="m15 5 4 4M4 20l4-.8L19 8a2.1 2.1 0 0 0-3-3L5 16l-1 4Z" /></>,
    trash: <><path d="M3 6h18M8 6V4h8v2m3 0-1 14H6L5 6m4 4v6m6-6v6" /></>,
    lock: <><rect x="4" y="10" width="16" height="11" rx="2" /><path d="M8 10V7a4 4 0 0 1 8 0v3m-4 5v2" /></>,
    filter: <><path d="M4 5h16M7 12h10m-7 7h4" /><circle cx="8" cy="5" r="1.5" /><circle cx="14" cy="12" r="1.5" /><circle cx="11" cy="19" r="1.5" /></>,
  };
  return <svg {...common}>{paths[name] || paths.grid}</svg>;
}

function Badge({ status }) {
  const label = status?.toLowerCase() || 'unknown';
  const display = {
    IN_STOCK: 'In stock',
    LOW_STOCK: 'Low stock',
    OUT_OF_STOCK: 'Out of stock',
  }[status] || status || 'Unknown';
  return <span className={`badge ${label}`}><i />{display}</span>;
}

function Empty({ title, note }) {
  return <div className="empty"><div className="empty-icon"><Icon name="box" size={22} /></div><strong>{title}</strong><span>{note}</span></div>;
}

function App() {
  const [auth, setAuth] = useState(null);
  const [authError, setAuthError] = useState('');
  const signOut = useCallback((message = '') => {
    setAuth(null);
    setAuthError(message);
  }, []);

  async function authenticate(credentials) {
    setAuthError('');
    const registering = credentials.mode === 'register';
    const result = await request(registering ? '/api/auth/register' : '/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(registering
        ? { displayName: credentials.displayName, email: credentials.email, password: credentials.password }
        : { identifier: credentials.identifier, password: credentials.password }),
    });
    const profile = await request('/api/users/me', {}, result.accessToken);
    setAuth({ ...result, user: profile });
  }

  if (!auth) return <AuthScreen error={authError} onAuthenticate={authenticate} />;
  return <Dashboard key={auth.accessToken} auth={auth} onSignOut={signOut} />;
}

function Dashboard({ auth, onSignOut }) {
  const [page, setPage] = useState('Overview');
  const [products, setProducts] = useState([]);
  const [productPage, setProductPage] = useState({
    content: [],
    page: 0,
    size: 20,
    totalElements: 0,
    totalPages: 0,
  });
  const [productPageNumber, setProductPageNumber] = useState(0);
  const [productPageLoading, setProductPageLoading] = useState(true);
  const [orders, setOrders] = useState([]);
  const [orderPage, setOrderPage] = useState(0);
  const [orderStatusFilter, setOrderStatusFilter] = useState('All statuses');
  const [orderPageInfo, setOrderPageInfo] = useState({
    page: 0,
    size: 20,
    totalElements: 0,
    totalPages: 0,
    first: true,
    last: true,
    statusSummary: { pending: 0, confirmed: 0, rejected: 0 },
  });
  const [analytics, setAnalytics] = useState(null);
  const [loading, setLoading] = useState(true);
  const [ordersLoading, setOrdersLoading] = useState(true);
  const [ordersError, setOrdersError] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [query, setQuery] = useState('');
  const [productSearch, setProductSearch] = useState('');
  const [showProductForm, setShowProductForm] = useState(false);
  const [editingProduct, setEditingProduct] = useState(null);
  const [categoryFilter, setCategoryFilter] = useState('All categories');
  const [statusFilter, setStatusFilter] = useState('All stock');
  const orderRequestId = useRef(0);
  const isAdmin = auth.user.role === 'ADMIN';

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setProductPageLoading(true);
      setProductSearch(query.trim());
      setProductPageNumber(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [query]);

  const refresh = useCallback(async () => {
    const requestId = orderRequestId.current + 1;
    orderRequestId.current = requestId;
    setError('');
    setOrdersError('');
    try {
      const orderParams = new URLSearchParams({ page: String(orderPage), size: '20' });
      if (orderStatusFilter !== 'All statuses') orderParams.set('status', orderStatusFilter);
      const productParams = new URLSearchParams({ page: String(productPageNumber), size: '20' });
      if (productSearch) productParams.set('search', productSearch);
      if (categoryFilter !== 'All categories') productParams.set('category', categoryFilter);
      if (statusFilter !== 'All stock') productParams.set('stockStatus', statusFilter);
      const [productRows, productPageResult, orderResult, analyticsRow] = await Promise.all([
        request(`${INVENTORY_API}/api/products`, {}, auth.accessToken),
        request(`${INVENTORY_API}/api/products/page?${productParams}`, {}, auth.accessToken),
        request(`${ORDER_API}/api/orders?${orderParams}`, {}, auth.accessToken),
        isAdmin ? request('/api/products/admin/analytics', {}, auth.accessToken) : Promise.resolve(null),
      ]);
      if (requestId !== orderRequestId.current) return;
      setProducts(productRows);
      setProductPage(productPageResult);
      setOrders(orderResult.content);
      setOrderPageInfo(orderResult);
      setAnalytics(analyticsRow);
    } catch (err) {
      if (requestId !== orderRequestId.current) return;
      if (err.status === 401) {
        onSignOut('Your session expired. Sign in again to continue.');
      } else {
        setError(`${err.message}. Check that the services are running and try again.`);
        setOrdersError(err.message);
      }
    } finally {
      if (requestId === orderRequestId.current) {
        setLoading(false);
        setOrdersLoading(false);
        setProductPageLoading(false);
      }
    }
  }, [auth.accessToken, categoryFilter, isAdmin, onSignOut, orderPage, orderStatusFilter,
    productPageNumber, productSearch, statusFilter]);

  useEffect(() => { refresh(); }, [refresh]);
  useEffect(() => {
    const timer = window.setInterval(refresh, 5000);
    return () => window.clearInterval(timer);
  }, [refresh]);
  useEffect(() => {
    if (productPage.totalPages === 0 && productPageNumber > 0) {
      setProductPageNumber(0);
    } else if (productPageNumber >= productPage.totalPages && productPage.totalPages > 0) {
      setProductPageNumber(productPage.totalPages - 1);
    }
  }, [productPage.totalPages, productPageNumber]);
  useEffect(() => {
    if (!notice) return undefined;
    const timer = window.setTimeout(() => setNotice(''), 4000);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const stats = useMemo(() => analytics ? ({
    productCount: analytics.totalProducts,
    units: analytics.totalStockUnits,
    lowStock: analytics.lowStockProducts,
    outOfStock: analytics.outOfStockProducts,
    value: analytics.inventoryValue,
  }) : ({
    productCount: products.length,
    units: products.reduce((sum, product) => sum + product.quantityOnHand, 0),
    lowStock: products.filter((product) => product.quantityOnHand > 0 && product.quantityOnHand <= 10).length,
    outOfStock: products.filter((product) => product.quantityOnHand === 0).length,
    value: products.reduce((sum, product) => sum + Number(product.price || 0) * product.quantityOnHand, 0),
  }), [analytics, products]);

  const go = (next) => {
    setPage(next);
    if (next !== 'Orders') {
      setOrderPage(0);
      setOrderStatusFilter('All statuses');
    }
    setError('');
    setNotice('');
  };

  const changeOrderPage = (nextPage) => {
    setOrdersLoading(true);
    setOrderPage(nextPage);
  };

  const changeOrderStatusFilter = (nextStatus) => {
    setOrdersLoading(true);
    setOrderStatusFilter(nextStatus);
    setOrderPage(0);
  };

  const changeProductPage = (nextPage) => {
    setProductPageLoading(true);
    setProductPageNumber(nextPage);
  };

  const changeCategoryFilter = (nextCategory) => {
    setProductPageLoading(true);
    setCategoryFilter(nextCategory);
    setProductPageNumber(0);
  };

  const changeStockFilter = (nextStatus) => {
    setProductPageLoading(true);
    setStatusFilter(nextStatus);
    setProductPageNumber(0);
  };

  async function saveProduct(event) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const product = {
      sku: form.get('sku'),
      name: form.get('name'),
      category: form.get('category'),
      price: Number(form.get('price')),
    };
    if (!editingProduct) product.quantityOnHand = Number(form.get('quantityOnHand'));
    try {
      await request(`${INVENTORY_API}/api/products${editingProduct ? `/${editingProduct.id}` : ''}`, {
        method: editingProduct ? 'PUT' : 'POST',
        body: JSON.stringify(product),
      }, auth.accessToken);
      setShowProductForm(false);
      setNotice(editingProduct ? 'Product details updated.' : 'Product added to your inventory.');
      setEditingProduct(null);
      await refresh();
    } catch (err) { setError(err.message); }
  }

  async function updateStock(product, value) {
    if (!isAdmin) {
      setError('Only administrators can update stock.');
      return;
    }
    const quantityOnHand = Number(value);
    if (!Number.isInteger(quantityOnHand) || quantityOnHand < 0) {
      setError('Stock quantity must be a non-negative whole number.');
      return;
    }
    try {
      await request(`${INVENTORY_API}/api/products/${product.id}/stock`, {
        method: 'PUT',
        body: JSON.stringify({ quantityOnHand }),
      }, auth.accessToken);
      setNotice(`${product.name} stock updated.`);
      await refresh();
    } catch (err) { setError(err.message); }
  }

  async function deleteProduct(product) {
    if (!window.confirm(`Delete ${product.name}? Products must have zero stock before they can be deleted.`)) return;
    try {
      await request(`${INVENTORY_API}/api/products/${product.id}`, {
        method: 'DELETE',
      }, auth.accessToken);
      setNotice(`${product.name} deleted.`);
      await refresh();
    } catch (err) { setError(err.message); }
  }

  async function trackOrder(orderId) {
    for (let attempt = 0; attempt < 15; attempt += 1) {
      await new Promise((resolve) => window.setTimeout(resolve, 2000));
      try {
        const latest = await request(`${ORDER_API}/api/orders/${orderId}`, {}, auth.accessToken);
        setOrders((current) => current.map((order) => order.id === latest.id ? latest : order));
        if (latest.status !== 'PENDING') {
          await refresh();
          setNotice(`Order ${orderId.slice(0, 8)} ${latest.status.toLowerCase()}; inventory has been refreshed.`);
          return;
        }
      } catch (err) {
        setError(`Could not refresh order status: ${err.message}`);
        return;
      }
    }
    await refresh();
  }

  async function createOrder(event) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    try {
      const order = await request(`${ORDER_API}/api/orders`, {
        method: 'POST',
        body: JSON.stringify({ productId: form.get('productId'), quantity: Number(form.get('quantity')) }),
      }, auth.accessToken);
      setPage('Orders');
      setOrderPage(0);
      setOrderStatusFilter('All statuses');
      setOrdersLoading(true);
      setError('');
      setNotice(`Order ${order.id.slice(0, 8)} created. Inventory is processing it now.`);
      void trackOrder(order.id);
      await refresh();
    } catch (err) { setError(err.message); }
  }

  const nav = [{
    title: 'WORKSPACE',
    items: [
      { label: 'Overview', icon: 'grid' },
      { label: 'Products', icon: 'box' },
      { label: 'Orders', icon: 'orders' },
    ],
  }, ...(isAdmin ? [{
    title: 'MONITORING',
    items: [{ label: 'Order activity', icon: 'activity' }],
  }] : [])];
  const categories = [...new Set(products.map((product) => product.category))].sort();
  const filteredOrders = orders.filter((order) =>
    `${order.id} ${order.productId} ${order.status}`.toLowerCase().includes(query.toLowerCase()));
  const pageTitles = {
    Overview: isAdmin
      ? ['Overview', 'Here’s what’s happening across your operations.']
      : ['My dashboard', 'Track your orders and browse available products.'],
    Products: ['Products & inventory', isAdmin
      ? 'Manage your catalog and keep stock levels in sync.'
      : 'Browse products and check current availability.'],
    Orders: [isAdmin ? 'All orders' : 'Your orders', 'Track order status from request through inventory confirmation.'],
    'Create order': ['Create order', 'Submit an order and let inventory availability decide the outcome.'],
    'Order activity': ['Order activity', 'A live view of order creation and asynchronous status updates.'],
  };

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <button className="brand" onClick={() => go('Overview')} aria-label="StockPulse home">
          <span className="brand-mark"><span /></span><span>stock<span className="brand-light">pulse</span></span>
        </button>
        <div className="workspace-switch"><span className="workspace-avatar">S</span><span><b>StockPulse</b><small>{isAdmin ? 'Admin workspace' : 'Customer workspace'}</small></span><span className="switch-dots">•••</span></div>
        <nav>
          {nav.map((section) => <div className="nav-section" key={section.title}>
            <div className="nav-heading">{section.title}</div>
            {section.items.map((item) => <button key={item.label} className={`nav-item ${page === item.label ? 'active' : ''}`} onClick={() => go(item.label)}>
              <Icon name={item.icon} /><span>{item.label}</span>              {item.label === 'Orders' && orderPageInfo.totalElements > 0 && <span className="nav-count">{orderPageInfo.totalElements}</span>}
            </button>)}
          </div>)}
        </nav>
        <div className="sidebar-bottom">
          <div className="service-state"><span className={error ? 'state-dot down' : loading ? 'state-dot checking' : 'state-dot'} />{error ? 'API connection issue' : loading ? 'Connecting to services' : 'All systems operational'}</div>
          <div className="profile"><div className="profile-avatar">{auth.user.displayName.slice(0, 1).toUpperCase()}</div><div><b>{auth.user.displayName}</b><small>{auth.user.role}</small></div></div>
        </div>
      </aside>

      <main className="main-area">
        <header className="topbar">
          <div className="breadcrumbs"><span>Workspace</span><Icon name="chevron" size={15} /><strong>{page}</strong></div>
          <div className="top-actions">
            <label className="searchbox"><Icon name="search" size={17} /><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search products or orders..." aria-label="Search products by name or SKU and orders" /><kbd>⌘ K</kbd></label>
            <button className="icon-button" onClick={refresh} aria-label="Refresh data"><Icon name="refresh" /></button>
            <button className="admin-access" onClick={() => onSignOut('')}>
              <Icon name="lock" size={15} />Sign out
            </button>
          </div>
        </header>

        <section className="content">
          <div className="page-heading">
            <div><div className="eyebrow">STOCKPULSE / OPERATIONS</div><h1>{pageTitles[page]?.[0]}</h1><p>{pageTitles[page]?.[1]}</p></div>
            {page === 'Products' && isAdmin && <button className="button primary" onClick={() => { setEditingProduct(null); setShowProductForm((open) => !open); }}><Icon name="plus" size={17} />Add product</button>}
            {page === 'Orders' && !isAdmin && <button className="button primary" onClick={() => go('Create order')}><Icon name="plus" size={17} />Create order</button>}
          </div>

          {error && <div className="alert error"><Icon name="alert" size={18} /><span>{error}</span><button onClick={refresh}>Retry</button><button className="alert-close" onClick={() => setError('')} aria-label="Dismiss error">×</button></div>}
          {notice && <div className="alert success"><span className="success-check">✓</span><span>{notice}</span><button className="alert-close" onClick={() => setNotice('')} aria-label="Dismiss notice">×</button></div>}
          {loading && <div className="loading-bar"><span /></div>}

          {page === 'Overview' && (isAdmin
            ? <Overview products={products} orders={orders} stats={stats} loading={loading} onNavigate={go} />
            : <CustomerOverview orders={orders} products={products} orderPageInfo={orderPageInfo} onNavigate={go} />)}
          {page === 'Products' && <Products
            products={productPage.content}
            pageInfo={productPage}
            loading={productPageLoading}
            onPageChange={changeProductPage}
            categories={categories}
            categoryFilter={categoryFilter}
            onCategoryFilter={changeCategoryFilter}
            statusFilter={statusFilter}
            onStatusFilter={changeStockFilter}
            showForm={showProductForm}
            editingProduct={editingProduct}
            isAdmin={isAdmin}
            onSave={saveProduct}
            onEdit={(product) => { setEditingProduct(product); setShowProductForm(true); }}
            onStock={updateStock}
            onDelete={deleteProduct}
            onClose={() => { setShowProductForm(false); setEditingProduct(null); }}
          />}
          {page === 'Orders' && <Orders
            orders={filteredOrders}
            products={products}
            isAdmin={isAdmin}
            pageInfo={orderPageInfo}
            statusFilter={orderStatusFilter}
            loading={ordersLoading}
            error={ordersError}
            onStatusFilter={changeOrderStatusFilter}
            onPageChange={changeOrderPage}
            onRetry={refresh}
          />}
          {page === 'Create order' && !isAdmin && <CreateOrder products={products} onSubmit={createOrder} onCancel={() => go('Orders')} />}
          {page === 'Order activity' && isAdmin && <Activity orders={orders} products={products} />}
        </section>
        <footer className="footer"><span>StockPulse Operations</span><span>Inventory stays accurate, automatically.</span><span>v1.0.0</span></footer>
      </main>
    </div>
  );
}

function Overview({ products, orders, stats, loading, onNavigate }) {
  const recentOrders = orders.slice(0, 5);
  const lowProducts = products.filter((product) => product.quantityOnHand <= 10).slice(0, 4);
  return <>
    <div className="stats-grid">
      <StatCard label="Total products" value={number(stats.productCount)} foot="Active catalog" icon="box" tone="blue" />
      <StatCard label="Total stock units" value={number(stats.units)} foot="Across all products" icon="grid" tone="violet" />
      <StatCard label="Low stock products" value={number(stats.lowStock)} foot="10 units or fewer" icon="alert" tone={stats.lowStock ? 'amber' : 'green'} />
      <StatCard label="Out of stock" value={number(stats.outOfStock)} foot="Unavailable to order" icon="alert" tone={stats.outOfStock ? 'red' : 'green'} />
      <StatCard label="Inventory value" value={currency(stats.value)} foot="Available units × price" icon="trend" tone="green" />
    </div>
    <div className="overview-grid">
      <section className="panel recent-panel">
        <div className="panel-header"><div><h2>Recent orders</h2><p>Latest activity from your order queue</p></div><button className="text-button" onClick={() => onNavigate('Orders')}>View all <Icon name="arrow" size={15} /></button></div>
        {recentOrders.length ? <OrderTable orders={recentOrders} products={products} compact /> : <Empty title={loading ? 'Loading orders…' : 'No orders yet'} note="New orders will appear here as soon as they’re created." />}
      </section>
      <section className="panel stock-panel">
        <div className="panel-header"><div><h2>Stock watch</h2><p>Products that may need attention</p></div><button className="icon-button small" onClick={() => onNavigate('Products')} aria-label="View all products"><Icon name="arrow" size={16} /></button></div>
        {lowProducts.length ? <div className="stock-list">{lowProducts.map((product) => <div className="stock-row" key={product.id}><div className="product-avatar">{product.name.slice(0, 1).toUpperCase()}</div><div className="stock-info"><b>{product.name}</b><small>{product.sku} · {product.category}</small></div><div className="stock-count"><b>{number(product.quantityOnHand)}</b><small>left</small></div></div>)}</div> : <Empty title={loading ? 'Checking stock…' : 'Stock levels look good'} note="Low stock items will show here." />}
        <button className="stock-link" onClick={() => onNavigate('Products')}>Manage inventory <Icon name="arrow" size={15} /></button>
      </section>
    </div>
    <div className="tip-banner"><div className="tip-icon"><Icon name="activity" size={20} /></div><div><b>Orders update in real time</b><span>Every order is checked against current stock. Inventory is reserved atomically to prevent overselling.</span></div><button onClick={() => onNavigate('Order activity')}>View activity <Icon name="arrow" size={15} /></button></div>
  </>;
}

function CustomerOverview({ orders, products, orderPageInfo, onNavigate }) {
  const { pending, confirmed, rejected } = orderPageInfo.statusSummary;
  return <>
    <div className="stats-grid customer-stats">
      <StatCard label="Your orders" value={number(orderPageInfo.totalElements)} foot="Order history" icon="orders" tone="blue" />
      <StatCard label="Processing" value={number(pending)} foot="Awaiting inventory" icon="activity" tone="amber" />
      <StatCard label="Confirmed" value={number(confirmed)} foot="Successfully reserved" icon="trend" tone="green" />
      <StatCard label="Rejected" value={number(rejected)} foot="Unavailable stock" icon="alert" tone={rejected ? 'red' : 'green'} />
    </div>
    <section className="panel recent-panel">
      <div className="panel-header"><div><h2>Recent orders</h2><p>Your order status updates after inventory processing</p></div><button className="text-button" onClick={() => onNavigate('Orders')}>View all <Icon name="arrow" size={15} /></button></div>
      {orders.length ? <OrderTable orders={orders.slice(0, 5)} products={products} compact /> : <Empty title="No orders yet" note="Browse the catalog to place your first order." />}
    </section>
    <div className="tip-banner"><div className="tip-icon"><Icon name="box" size={20} /></div><div><b>Ready to order?</b><span>Browse live product availability and submit an order. Stock is checked asynchronously.</span></div><button onClick={() => onNavigate('Products')}>Browse products <Icon name="arrow" size={15} /></button></div>
  </>;
}

function StatCard({ label, value, foot, icon, tone }) {
  return <article className="stat-card"><div className={`stat-icon ${tone}`}><Icon name={icon} size={19} /></div><div className="stat-label">{label}</div><div className="stat-value">{value}</div><div className="stat-foot"><span className="stat-foot-mark"><Icon name={icon === 'alert' ? 'alert' : 'trend'} size={13} /></span>{foot}</div></article>;
}

function AuthScreen({ error, onAuthenticate }) {
  const [mode, setMode] = useState('login');
  const [submitting, setSubmitting] = useState(false);
  const registering = mode === 'register';

  async function submit(event) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    setSubmitting(true);
    try {
      await onAuthenticate({
        mode,
        displayName: form.get('displayName'),
        email: form.get('email'),
        identifier: form.get('identifier'),
        password: form.get('password'),
      });
    } catch {
      // The parent displays the backend's safe authentication error.
    } finally {
      setSubmitting(false);
    }
  }

  return <main className="auth-page">
    <div className="auth-brand"><span className="brand-mark"><span /></span><span>stock<span className="brand-light">pulse</span></span></div>
    <form className="auth-card" onSubmit={submit}>
      <div className="auth-kicker">SECURE WORKSPACE</div>
      <h1>{registering ? 'Create your account' : 'Welcome back'}</h1>
      <p>{registering ? 'Register as a customer to browse and track orders.' : 'Customers use their email; administrators use their configured username.'}</p>
      {error && <div className="alert error auth-error"><Icon name="alert" size={18} /><span>{error}</span></div>}
      {registering && <label>Full name<input name="displayName" required maxLength="160" autoComplete="name" /></label>}
      {registering
        ? <label>Email<input name="email" type="email" required maxLength="255" autoComplete="email" /></label>
        : <label>Email or admin username<input name="identifier" required maxLength="255" autoComplete="username" /></label>}
      <label>Password<input name="password" type="password" required minLength={registering ? 12 : 1} maxLength="72" autoComplete={registering ? 'new-password' : 'current-password'} /></label>
      {registering && <small className="password-hint">Use at least 12 characters. Passwords are stored as BCrypt hashes.</small>}
      <button className="button primary auth-submit" type="submit" disabled={submitting}>
        {submitting ? 'Please wait…' : registering ? 'Create account' : 'Sign in'}
      </button>
      <div className="auth-switch">
        {registering ? 'Already have an account?' : 'New customer?'}
        <button type="button" onClick={() => setMode(registering ? 'login' : 'register')}>
          {registering ? 'Sign in' : 'Create an account'}
        </button>
      </div>
    </form>
    <div className="auth-footer">StockPulse · Secure inventory and order management</div>
  </main>;
}

function Products({
  products, pageInfo, loading, onPageChange, categories, categoryFilter, onCategoryFilter,
  statusFilter, onStatusFilter,
  showForm, editingProduct, isAdmin, onSave, onEdit, onStock, onDelete, onClose,
}) {
  const start = pageInfo.totalElements === 0 ? 0 : pageInfo.page * pageInfo.size + 1;
  const end = Math.min((pageInfo.page + 1) * pageInfo.size, pageInfo.totalElements);
  return <>
    {showForm && isAdmin && <ProductForm key={editingProduct?.id || 'new-product'} product={editingProduct} onSubmit={onSave} onCancel={onClose} />}
    <section className="panel table-panel">
      <div className="panel-header inventory-panel-header">
        <div><h2>Product inventory</h2><p>{number(pageInfo.totalElements)} products match your filters</p></div>
        <span className="table-caption">{isAdmin ? 'Administrator controls enabled' : 'Live availability · managed by StockPulse'}</span>
      </div>
      <div className="inventory-filters">
        <label><Icon name="filter" size={16} /><select aria-label="Filter by category" value={categoryFilter} onChange={(event) => onCategoryFilter(event.target.value)}>
          <option>All categories</option>{categories.map((category) => <option key={category}>{category}</option>)}
        </select></label>
        <select aria-label="Filter by stock status" value={statusFilter} onChange={(event) => onStatusFilter(event.target.value)}>
          <option>All stock</option><option value="IN_STOCK">In stock</option><option value="LOW_STOCK">Low stock</option><option value="OUT_OF_STOCK">Out of stock</option>
        </select>
      </div>
      {products.length ? <div className="table-scroll"><table className="inventory-table"><thead><tr><th>PRODUCT</th><th>SKU</th><th>CATEGORY</th><th>PRICE</th><th>AVAILABLE</th><th>STATUS</th><th>ACTIONS</th></tr></thead><tbody>
        {products.map((product) => <ProductRow key={product.id} product={product} isAdmin={isAdmin} onEdit={onEdit} onStock={onStock} onDelete={onDelete} />)}
      </tbody></table></div> : <Empty title={loading ? 'Loading products…' : 'No products match'} note="Adjust the search or filters, or add a product to your catalog." />}
      <div className="order-pagination">
        <span aria-live="polite">{loading ? 'Loading…' : `${number(start)}–${number(end)} of ${number(pageInfo.totalElements)}`}</span>
        <div className="order-pagination-actions">
          <button type="button" onClick={() => onPageChange(pageInfo.page - 1)} disabled={loading || pageInfo.page === 0}>Previous</button>
          <span>Page {pageInfo.totalPages === 0 ? 0 : pageInfo.page + 1} of {pageInfo.totalPages}</span>
          <button type="button" onClick={() => onPageChange(pageInfo.page + 1)} disabled={loading || pageInfo.page + 1 >= pageInfo.totalPages}>Next</button>
        </div>
      </div>
    </section>
  </>;
}

function ProductForm({ product, onSubmit, onCancel }) {
  return <form className="form-panel product-form" onSubmit={onSubmit}>
    <div className="form-heading"><div><h2>{product ? 'Edit product' : 'Add a product'}</h2><p>Changes are saved to the inventory database.</p></div></div>
    <div className="form-grid">
      <label>Product name<input name="name" required maxLength="160" defaultValue={product?.name || ''} placeholder="e.g. Studio Headphones" /></label>
      <label>SKU<input name="sku" required maxLength="80" defaultValue={product?.sku || ''} placeholder="e.g. AUDIO-042" /></label>
      <label>Category<input name="category" required maxLength="100" defaultValue={product?.category || ''} placeholder="e.g. Audio" /></label>
      <label>Unit price<input name="price" type="number" min="0" step="0.01" required defaultValue={product?.price ?? ''} placeholder="0.00" /></label>
      {!product && <label>Opening stock<input name="quantityOnHand" type="number" min="0" step="1" required placeholder="0" /></label>}
    </div>
    <div className="form-actions"><button className="button secondary" type="button" onClick={onCancel}>Cancel</button><button className="button primary" type="submit">{product ? 'Save changes' : 'Save product'}</button></div>
  </form>;
}

function ProductRow({ product, isAdmin, onEdit, onStock, onDelete }) {
  const [stock, setStock] = useState(String(product.quantityOnHand));
  useEffect(() => setStock(String(product.quantityOnHand)), [product.quantityOnHand]);
  const status = stockStatus(product);
  const categoryClass = product.category.toLowerCase().replace(/[^a-z0-9]+/g, '-');
  return <tr>
    <td><div className="table-product"><div className={`product-avatar category-${categoryClass}`} aria-hidden="true">{product.name.slice(0, 1).toUpperCase()}</div><div><b>{product.name}</b><small>Added {formatDate(product.createdAt)}</small></div></div></td>
    <td><span className="sku">{product.sku}</span></td>
    <td>{product.category}</td>
    <td className="price-cell">{currency(product.price)}</td>
    <td><span className={`quantity ${status.toLowerCase()}`}>{number(product.quantityOnHand)} units</span></td>
    <td><Badge status={status} /></td>
    <td><div className="product-actions">
      {isAdmin ? <>
        <button className="action-button" onClick={() => onEdit(product)} aria-label={`Edit ${product.name}`} title="Edit product"><Icon name="edit" size={15} /></button>
        <div className="stock-edit"><input aria-label={`Set stock for ${product.name}`} type="number" min="0" step="1" value={stock} onChange={(event) => setStock(event.target.value)} /><button className="mini-button" onClick={() => onStock(product, stock)} disabled={Number(stock) === product.quantityOnHand}>Stock</button></div>
        <button className="action-button danger" onClick={() => onDelete(product)} aria-label={`Delete ${product.name}`} title="Delete product"><Icon name="trash" size={15} /></button>
      </> : <span className="admin-only">Admin only</span>}
    </div></td>
  </tr>;
}

function Orders({
  orders, products, isAdmin, pageInfo, statusFilter, loading, error,
  onStatusFilter, onPageChange, onRetry,
}) {
  const start = pageInfo.totalElements === 0 ? 0 : pageInfo.page * pageInfo.size + 1;
  const end = Math.min((pageInfo.page + 1) * pageInfo.size, pageInfo.totalElements);
  return <section className="panel table-panel"><div className="panel-header order-panel-header">
    <div><h2>{isAdmin ? 'All orders' : 'Your orders'}</h2><p>{isAdmin ? 'Every request and its latest inventory status' : 'Only your orders are shown here'}</p></div>
    <label className="order-status-filter">Status
      <select aria-label="Filter orders by status" value={statusFilter} onChange={(event) => onStatusFilter(event.target.value)}>
        <option>All statuses</option><option value="PENDING">Pending</option>
        <option value="CONFIRMED">Confirmed</option><option value="REJECTED">Rejected</option>
      </select>
    </label>
  </div>
    {error
      ? <div className="order-load-error" role="alert">Could not load orders: {error}<button className="text-button" onClick={onRetry}>Retry</button></div>
      : orders.length
        ? <OrderTable orders={orders} products={products} />
        : <Empty title={loading ? 'Loading orders…' : statusFilter === 'All statuses' ? 'No orders yet' : 'No orders match this status'}
          note={loading ? 'Fetching your latest order history.' : 'Create an order or choose a different status filter.'} />}
    <div className="order-pagination">
      <span aria-live="polite">{loading ? 'Loading…' : `${number(start)}–${number(end)} of ${number(pageInfo.totalElements)}`}</span>
      <div className="order-pagination-actions">
        <button type="button" onClick={() => onPageChange(pageInfo.page - 1)} disabled={loading || pageInfo.first}>Previous</button>
        <span>Page {pageInfo.totalPages === 0 ? 0 : pageInfo.page + 1} of {pageInfo.totalPages}</span>
        <button type="button" onClick={() => onPageChange(pageInfo.page + 1)} disabled={loading || pageInfo.last}>Next</button>
      </div>
    </div>
  </section>;
}

function OrderTable({ orders, products, compact = false }) {
  const productById = new Map(products.map((product) => [product.id, product]));
  return <div className="table-scroll"><table><thead><tr><th>ORDER</th><th>PRODUCT</th><th>QUANTITY</th><th>STATUS</th><th>CREATED</th></tr></thead><tbody>
    {orders.map((order) => <tr key={order.id}><td><span className="order-id">#{order.id.slice(0, 8).toUpperCase()}</span></td><td><span className="product-cell">{productById.get(order.productId)?.name || `Product ${order.productId.slice(0, 8)}`}</span></td><td>{number(order.quantity)}</td><td><Badge status={order.status} /></td><td className="date-cell">{formatDate(order.createdAt)}</td></tr>)}
  </tbody></table>{compact && <div className="compact-caption">Showing the latest {orders.length} orders</div>}</div>;
}

function CreateOrder({ products, onSubmit, onCancel }) {
  const availableProducts = products.filter((product) => product.quantityOnHand > 0);
  return <div className="create-order-layout"><form className="form-panel order-form" onSubmit={onSubmit}>
    <div className="form-heading"><div><h2>Order details</h2><p>Order status is determined asynchronously by inventory.</p></div><span className="step-pill">01 <span>NEW ORDER</span></span></div>
    {availableProducts.length ? <>
      <label>Product<select name="productId" required defaultValue=""><option value="" disabled>Select a product</option>{products.map((product) => <option key={product.id} value={product.id} disabled={product.quantityOnHand === 0}>{product.name} — {currency(product.price)} · {product.quantityOnHand} available</option>)}</select></label>
      <label>Quantity<input name="quantity" type="number" min="1" step="1" required defaultValue="1" /></label>
      <div className="order-note"><Icon name="activity" size={18} /><span>Stock availability is checked when the order reaches the inventory service. This order will begin in <b>Pending</b> status.</span></div>
      <div className="form-actions"><button type="button" className="button secondary" onClick={onCancel}>Cancel</button><button className="button primary" type="submit">Submit order <Icon name="arrow" size={16} /></button></div>
    </> : <Empty title={products.length ? 'Currently out of stock' : 'No products yet'} note={products.length ? 'Ordering will be available when stock is replenished.' : 'Products will appear here when the catalog is ready.'} />}
  </form><aside className="order-summary"><span className="summary-kicker">ORDER FLOW</span><div className="flow-item"><span className="flow-number">1</span><div><b>Order created</b><small>Saved with pending status</small></div></div><div className="flow-line" /><div className="flow-item"><span className="flow-number">2</span><div><b>Stock checked</b><small>Inventory reserves available units</small></div></div><div className="flow-line" /><div className="flow-item"><span className="flow-number">3</span><div><b>Order updated</b><small>Confirmed or rejected via Kafka</small></div></div></aside></div>;
}

function Activity({ orders, products }) {
  const productById = new Map(products.map((product) => [product.id, product]));
  const activities = orders.flatMap((order) => {
    const name = productById.get(order.productId)?.name || `Product ${order.productId.slice(0, 8)}`;
    const rows = [{ id: `${order.id}-created`, type: 'OrderCreated', detail: `${number(order.quantity)} × ${name}`, status: 'PENDING', time: order.createdAt, order }];
    if (order.status !== 'PENDING') rows.push({
      id: `${order.id}-status`, type: 'OrderStatusUpdated', detail: `Inventory returned ${order.status.toLowerCase()}`,
      status: order.status, time: order.updatedAt, order,
    });
    return rows;
  }).sort((a, b) => new Date(b.time) - new Date(a.time));
  return <><div className="activity-summary"><div className="activity-summary-icon"><Icon name="activity" /></div><div><b>Asynchronous event pipeline</b><span>Orders move through Kafka between the order and inventory services.</span></div><span className="pipeline-live"><i /> LIVE DATA</span></div>
    <section className="panel table-panel"><div className="panel-header"><div><h2>Event timeline</h2><p>Derived from persisted order state and timestamps</p></div><span className="orders-total">{activities.length} events</span></div>
      {activities.length ? <div className="table-scroll"><table><thead><tr><th>EVENT</th><th>ORDER</th><th>DETAIL</th><th>RESULT</th><th>TIME</th></tr></thead><tbody>{activities.map((event) => <tr key={event.id}><td><span className={`event-type ${event.type === 'OrderCreated' ? 'created' : 'updated'}`}><span />{event.type}</span></td><td><span className="order-id">#{event.order.id.slice(0, 8).toUpperCase()}</span></td><td>{event.detail}</td><td><Badge status={event.status} /></td><td className="date-cell">{formatDate(event.time)}</td></tr>)}</tbody></table></div> : <Empty title="No order activity yet" note="Order events will appear here as orders are processed." />}
    </section>
  </>;
}

export default App;
