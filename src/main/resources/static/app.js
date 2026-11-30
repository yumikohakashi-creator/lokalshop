/* LokalShop — standalone vanilla JavaScript terintegrasi Spring Boot REST API. */
(() => {
  "use strict";

  const STORAGE_KEY = "lokalshop_app_state_v3";
  const API_BASE = "/api";
  const ADMIN_FEE = 2000;
  const SUPER_BOOST_FEE = 5000;

  // Native DOM helpers
  const SVG_NS = "http://www.w3.org/2000/svg";
  const svgTags = new Set([
    "svg",
    "g",
    "path",
    "rect",
    "circle",
    "ellipse",
    "line",
    "polyline",
    "polygon",
    "defs",
    "linearGradient",
    "stop",
  ]);
  function fragment({ children }) {
    const node = document.createDocumentFragment();
    appendChildren(node, children);
    return node;
  }
  function appendChildren(parent, children) {
    for (const child of children.flat(Infinity)) {
      if (child === null || child === undefined || typeof child === "boolean") continue;
      parent.appendChild(child instanceof Node ? child : document.createTextNode(String(child)));
    }
  }
  function el(tag, props = {}, ...children) {
    props = props || {};
    if (typeof tag === "function") return tag({ ...props, children });
    const node = svgTags.has(tag)
      ? document.createElementNS(SVG_NS, tag)
      : document.createElement(tag);
    appendChildren(node, children);
    for (const [key, value] of Object.entries(props)) {
      if (key === "key" || value === undefined || value === null) continue;
      if (key.startsWith("on") && typeof value === "function") {
        const event =
          key === "onChange" ? (tag === "select" ? "change" : "input") : key.slice(2).toLowerCase();
        node.addEventListener(event, value);
      } else if (key === "value") {
        node.value = value;
        node.dataset.controlled = "true";
      } else if (["disabled", "required", "readOnly", "noValidate", "checked"].includes(key)) {
        node[key] = Boolean(value);
      } else if (value !== false || key.startsWith("aria-")) {
        const attribute =
          key === "className"
            ? "class"
            : key.replace(/^stroke([A-Z])/, (_, c) => "stroke-" + c.toLowerCase());
        node.setAttribute(attribute, String(value));
      }
    }
    if (tag === "button" && !props.type) node.type = "button";
    return node;
  }

  let renderQueued = false;
  let previousScreen = null;
  let previousModal = "";
  let toastTimer;
  let scanTimer;
  let expireCurrentPayment = () => {};

  async function copyPaymentValue(value, notify) {
    try {
      if (!navigator.clipboard?.writeText) throw new Error("Clipboard unavailable");
      await navigator.clipboard.writeText(value);
      notify("Berhasil disalin");
    } catch (_) {
      window.prompt("Salin nominal pembayaran berikut:", value);
      notify("Salin nilai pembayaran dari dialog yang ditampilkan.");
    }
  }

  function createSetter(read, write) {
    return (value) => {
      write(typeof value === "function" ? value(read()) : value);
      if (!renderQueued) {
        renderQueued = true;
        queueMicrotask(render);
      }
    };
  }

  function render() {
    renderQueued = false;
    const root = document.getElementById("root");
    const controls = Array.from(root.querySelectorAll("button,input,select,textarea"));
    const active = document.activeElement;
    const focusIndex = controls.indexOf(active);
    const keepFocus = previousScreen === screen && previousModal === modal;
    const uncontrolled = controls.map((node) => (node.dataset.controlled ? null : node.value));
    let selection;
    try {
      if (active && active.selectionStart !== null)
        selection = [active.selectionStart, active.selectionEnd];
    } catch (_) {}
    const oldDialog = root.querySelector('[role="dialog"]');
    const dialogScroll = oldDialog?.scrollTop || 0;
    root.replaceChildren(renderApp());
    const nextControls = Array.from(root.querySelectorAll("button,input,select,textarea"));
    if (keepFocus) {
      nextControls.forEach((node, index) => {
        if (
          uncontrolled[index] != null &&
          !node.dataset.controlled &&
          node.matches("input,textarea,select")
        )
          node.value = uncontrolled[index];
      });
      if (focusIndex >= 0 && nextControls[focusIndex]) {
        const target = nextControls[focusIndex];
        target.focus({ preventScroll: true });
        if (selection && target.setSelectionRange) {
          try {
            target.setSelectionRange(...selection);
          } catch (_) {}
        }
      }
      const dialog = root.querySelector('[role="dialog"]');
      if (dialog) dialog.scrollTop = dialogScroll;
    } else if (modal) {
      root.querySelector('[role="dialog"] button')?.focus({ preventScroll: true });
    }
    previousScreen = screen;
    previousModal = modal;
  }

  // Titik Safe COD sekitar Kampus SV IPB Pajajaran & Bogor Tengah
  const SAFE_COD_POINTS = [
    { name: "Gerbang Utama SV IPB Pajajaran", lat: -6.5892, lng: 106.8062 },
    { name: "Taman Kencana", lat: -6.5878, lng: 106.8016 },
    { name: "Taman Sempur", lat: -6.5912, lng: 106.7998 },
    { name: "Botani Square", lat: -6.6015, lng: 106.8054 },
    { name: "Stasiun Bogor", lat: -6.5956, lng: 106.7905 },
    { name: "Sentul City", lat: -6.5675, lng: 106.8576 },
  ];

  function calcDistanceKm(lat1, lon1, lat2, lon2) {
    const R = 6371;
    const dLat = ((lat2 - lat1) * Math.PI) / 180;
    const dLon = ((lon2 - lon1) * Math.PI) / 180;
    const a =
      Math.sin(dLat / 2) * Math.sin(dLat / 2) +
      Math.cos((lat1 * Math.PI) / 180) *
        Math.cos((lat2 * Math.PI) / 180) *
        Math.sin(dLon / 2) *
        Math.sin(dLon / 2);
    return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  }

  function formatDistLabel(km) {
    if (km < 1) return `${Math.max(100, Math.round(km * 1000))} m`;
    return `${km.toFixed(1).replace(".", ",")} km`;
  }

  // Helper kompresi gambar upload ke DataURL (maks 720px)
  function readAndCompressImage(file) {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = (ev) => {
        const img = new Image();
        img.onload = () => {
          const maxDim = 720;
          let { width, height } = img;
          if (width > maxDim || height > maxDim) {
            if (width > height) {
              height = Math.round((height * maxDim) / width);
              width = maxDim;
            } else {
              width = Math.round((width * maxDim) / height);
              height = maxDim;
            }
          }
          const canvas = document.createElement("canvas");
          canvas.width = width;
          canvas.height = height;
          const ctx = canvas.getContext("2d");
          ctx.drawImage(img, 0, 0, width, height);
          resolve(canvas.toDataURL("image/jpeg", 0.82));
        };
        img.onerror = reject;
        img.src = ev.target.result;
      };
      reader.onerror = reject;
      reader.readAsDataURL(file);
    });
  }

  const initialProducts = [
    {
      id: 1,
      name: "Jaket Denim Levi’s Vintage",
      price: 185000,
      category: "Fashion",
      condition: "Preloved - Seperti Baru",
      distance: "800 m",
      lat: -6.5878,
      lng: 106.8016,
      image: 0,
      customImage: null,
      stock: 1,
      seller: "Raka Pratama",
      sellerEmail: "raka@lokalshop.id",
      boosted: true,
      description:
        "Ukuran L fit XL, bahan denim tebal tapi adem dipakai ke kampus. Sudah dicuci bersih, siap cek langsung saat COD.",
    },
    {
      id: 2,
      name: "Kalkulator Ilmiah Casio fx-991ES",
      price: 145000,
      category: "Alat Kuliah",
      condition: "Preloved - Seperti Baru",
      distance: "600 m",
      lat: -6.5892,
      lng: 106.8062,
      image: 2,
      customImage: null,
      stock: 1,
      seller: "Yumiko",
      sellerEmail: "yumiko@lokalshop.id",
      boosted: true,
      description:
        "Tombol empuk semua, layar jernih, baterai awet, lengkap dengan tutup geser bawaan. Cocok untuk praktikum & ujian.",
    },
    {
      id: 3,
      name: "Lampu Meja Belajar LED Lipat",
      price: 65000,
      category: "Rumah",
      condition: "Baru",
      distance: "900 m",
      lat: -6.5912,
      lng: 106.7998,
      image: 3,
      customImage: null,
      stock: 1,
      seller: "Yumiko",
      sellerEmail: "yumiko@lokalshop.id",
      description:
        "Kondisi baru belum terpakai, 3 tingkat kecerahan cahaya hangat dan putih, hemat listrik di kamar kos.",
    },
    {
      id: 4,
      name: "Kipas Angin Meja Mini Portable",
      price: 75000,
      category: "Elektronik",
      condition: "Preloved - Seperti Baru",
      distance: "1,2 km",
      lat: -6.6015,
      lng: 106.8054,
      image: 1,
      customImage: null,
      stock: 1,
      seller: "Dinda Putri",
      sellerEmail: "dinda@lokalshop.id",
      description:
        "Angin kencang dan tidak berisik buat belajar di kos, pengisian daya pakai kabel USB Type-C.",
    },
    {
      id: 5,
      name: "Tas Ransel Laptop 15.6 Inch",
      price: 175000,
      category: "Alat Kuliah",
      condition: "Baru",
      distance: "1,4 km",
      lat: -6.5892,
      lng: 106.8062,
      image: 2,
      customImage: null,
      stock: 1,
      seller: "Asty Maharani",
      sellerEmail: "asty@lokalshop.id",
      description:
        "Kompartemen laptop empuk dengan banyak sekat charger dan tumbler. Bahan tahan percikan air hujan.",
    },
    {
      id: 6,
      name: "Rak Buku Susun Minimalis Kos",
      price: 95000,
      category: "Rumah",
      condition: "Preloved - Baik",
      distance: "2,1 km",
      lat: -6.5956,
      lng: 106.7905,
      image: 3,
      customImage: null,
      stock: 1,
      seller: "Nadia Safitri",
      sellerEmail: "nadia@lokalshop.id",
      description:
        "Kokoh untuk merapikan buku kuliah dan perlengkapan di meja kos. Mudah dibongkar pasang saat pindahan.",
    },
  ];

  const initialOrders = [
    {
      id: "LS-2026-0001",
      product: initialProducts[0],
      buyerName: "Yumiko",
      buyerEmail: "yumiko@lokalshop.id",
      sellerName: "Raka Pratama",
      sellerEmail: "raka@lokalshop.id",
      status: "Menunggu Konfirmasi",
      settledToSeller: false,
      place: "Gerbang Utama SV IPB Pajajaran",
      date: new Date(Date.now() + 86400000).toISOString().slice(0, 10),
      time: "16:30",
    },
    {
      id: "LS-2026-0002",
      product: initialProducts[2],
      buyerName: "Asty Maharani",
      buyerEmail: "asty@lokalshop.id",
      sellerName: "Yumiko",
      sellerEmail: "yumiko@lokalshop.id",
      status: "Menunggu Konfirmasi",
      settledToSeller: false,
      place: "Taman Sempur",
      date: new Date(Date.now() + 86400000).toISOString().slice(0, 10),
      time: "17:00",
    },
  ];

  function loadPersistedState() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY) || localStorage.getItem("lokalshop_app_state_v2");
      return raw ? JSON.parse(raw) : null;
    } catch (_) {
      return null;
    }
  }

  const saved = loadPersistedState();

  function savePersistedState() {
    try {
      localStorage.setItem(
        STORAGE_KEY,
        JSON.stringify({
          products,
          likes,
          orders,
          userId,
          name,
          email,
          loggedIn,
          wallets,
        }),
      );
    } catch (_) {}
  }

  const rupiah = (n) => `Rp ${Number(n || 0).toLocaleString("id-ID")}`;

  let screen = "home";
  const setScreen = createSetter(
    () => screen,
    (value) => {
      screen = value;
    },
  );
  let products = saved?.products || initialProducts;
  const setProducts = createSetter(
    () => products,
    (value) => {
      products = value;
      savePersistedState();
    },
  );
  let selected = products[0] || initialProducts[0];
  const setSelected = createSetter(
    () => selected,
    (value) => {
      selected = value;
    },
  );
  let category = "Semua";
  const setCategory = createSetter(
    () => category,
    (value) => {
      category = value;
    },
  );
  let query = "";
  const setQuery = createSetter(
    () => query,
    (value) => {
      query = value;
    },
  );
  let likes = saved?.likes || [];
  const setLikes = createSetter(
    () => likes,
    (value) => {
      likes = value;
      savePersistedState();
    },
  );
  let modal = "";
  const setModal = createSetter(
    () => modal,
    (value) => {
      modal = value;
    },
  );
  let toast = "";
  const setToast = createSetter(
    () => toast,
    (value) => {
      toast = value;
    },
  );
  let authLoading = false;
  const setAuthLoading = createSetter(
    () => authLoading,
    (value) => {
      authLoading = value;
    },
  );
  let scanning = false;
  const setScanning = createSetter(
    () => scanning,
    (value) => {
      scanning = value;
    },
  );
  let located = false;
  const setLocated = createSetter(
    () => located,
    (value) => {
      located = value;
    },
  );
  let userCoords = { lat: -6.5892, lng: 106.8062 };
  let locationLabel = "Bogor Tengah, Kota Bogor";
  let locationSourceText = "Area SV IPB Pajajaran • Jawa Barat";
  let radius = "5";
  const setRadius = createSetter(
    () => radius,
    (value) => {
      radius = value;
    },
  );
  let method = "E-wallet / QRIS";
  const setMethod = createSetter(
    () => method,
    (value) => {
      method = value;
    },
  );
  let paymentType = "order";
  const setPaymentType = createSetter(
    () => paymentType,
    (value) => {
      paymentType = value;
    },
  );
  let seconds = 899;
  const setSeconds = createSetter(
    () => seconds,
    (value) => {
      seconds = value;
    },
  );
  let locked = false;
  const setLocked = createSetter(
    () => locked,
    (value) => {
      locked = value;
    },
  );
  let orders = saved?.orders || initialOrders;
  const setOrders = createSetter(
    () => orders,
    (value) => {
      orders = value;
      savePersistedState();
    },
  );
  let activeOrder = 0;
  const setActiveOrder = createSetter(
    () => activeOrder,
    (value) => {
      activeOrder = value;
    },
  );
  let orderView = "Pembelian";
  const setOrderView = createSetter(
    () => orderView,
    (value) => {
      orderView = value;
    },
  );
  let outside = false;
  const setOutside = createSetter(
    () => outside,
    (value) => {
      outside = value;
    },
  );
  let place = "Gerbang Utama SV IPB Pajajaran";
  const setPlace = createSetter(
    () => place,
    (value) => {
      place = value;
    },
  );
  let date = new Date(Date.now() + 86400000).toISOString().slice(0, 10);
  const setDate = createSetter(
    () => date,
    (value) => {
      date = value;
    },
  );
  let time = "16:30";
  const setTime = createSetter(
    () => time,
    (value) => {
      time = value;
    },
  );
  let error = "";
  const setError = createSetter(
    () => error,
    (value) => {
      error = value;
    },
  );
  let userId = saved?.userId || null;
  const setUserId = createSetter(
    () => userId,
    (value) => {
      userId = value;
      savePersistedState();
    },
  );
  let name = saved?.name || "";
  const setName = createSetter(
    () => name,
    (value) => {
      name = value;
      savePersistedState();
    },
  );
  let email = saved?.email || "";
  const setEmail = createSetter(
    () => email,
    (value) => {
      email = value;
      savePersistedState();
    },
  );
  let password = "";
  const setPassword = createSetter(
    () => password,
    (value) => {
      password = value;
    },
  );
  let showPassword = false;
  const setShowPassword = createSetter(
    () => showPassword,
    (value) => {
      showPassword = value;
    },
  );
  let loggedIn = saved?.loggedIn ?? false;
  const setLoggedIn = createSetter(
    () => loggedIn,
    (value) => {
      loggedIn = value;
      savePersistedState();
    },
  );

  // Dompet disimpan per email pengguna: { [email]: { balance: number, transactions: [] } }
  let wallets = saved?.wallets || {};
  if (saved?.email && typeof saved?.balance === "number" && !wallets[saved.email.toLowerCase()]) {
    wallets[saved.email.toLowerCase()] = {
      balance: saved.balance,
      transactions: saved.transactions || [],
    };
  }
  const setWallets = createSetter(
    () => wallets,
    (value) => {
      wallets = value;
      savePersistedState();
    },
  );

  function getUserWallet(targetEmail) {
    const key = (targetEmail || "").trim().toLowerCase();
    if (!key) return { balance: 0, transactions: [] };
    return wallets[key] || { balance: 0, transactions: [] };
  }

  function updateUserWallet(targetEmail, updater) {
    const key = (targetEmail || "").trim().toLowerCase();
    if (!key) return;
    setWallets((prev) => {
      const current = prev[key] || { balance: 0, transactions: [] };
      const next = updater(current);
      return { ...prev, [key]: next };
    });
  }

  // Sinkronkan perubahan saldo ke backend PostgreSQL (jika endpoint tersedia)
  async function syncSaldoToServer(targetEmail, newBalance) {
    if (!targetEmail) return;
    try {
      await fetch(`${API_BASE}/pengguna/saldo`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: targetEmail, saldo: newBalance }),
      });
    } catch (_) {}
  }

  // Teruskan dana penjualan ke Dompet LokalShop milik penjual ketika pesanan selesai
  function settleOrderToSeller(targetOrder) {
    if (!targetOrder || targetOrder.settledToSeller) return;
    const sellerKey = (targetOrder.sellerEmail || "").trim().toLowerCase();
    const earned = Number(targetOrder.product?.price || 0);
    if (!sellerKey || earned <= 0) return;

    const currentBalance = Number(getUserWallet(sellerKey).balance || 0);
    const nextBalance = currentBalance + earned;

    updateUserWallet(sellerKey, (w) => ({
      balance: Number(w.balance || 0) + earned,
      transactions: [
        {
          title: `Hasil Penjualan: ${targetOrder.product.name}`,
          subtitle: `Pesanan ${targetOrder.id} selesai • Siap ditarik`,
          amount: `+${rupiah(earned)}`,
          type: "credit",
        },
        ...(w.transactions || []),
      ],
    }));
    syncSaldoToServer(sellerKey, nextBalance);
  }

  // Rekonsiliasi otomatis: setiap pesanan berstatus "Selesai" yang belum dikreditkan langsung masuk ke dompet penjual
  function reconcileCompletedOrders() {
    let changed = false;
    const nextOrders = orders.map((o) => {
      if (o.status === "Selesai" && !o.settledToSeller) {
        const sellerKey = (o.sellerEmail || "").trim().toLowerCase();
        const earned = Number(o.product?.price || 0);
        if (sellerKey && earned > 0) {
          const current = wallets[sellerKey] || { balance: 0, transactions: [] };
          const alreadyLogged = (current.transactions || []).some((tx) =>
            String(tx.subtitle || "").includes(o.id),
          );
          if (!alreadyLogged) {
            const nextBal = Number(current.balance || 0) + earned;
            wallets = {
              ...wallets,
              [sellerKey]: {
                balance: nextBal,
                transactions: [
                  {
                    title: `Hasil Penjualan: ${o.product.name}`,
                    subtitle: `Pesanan ${o.id} selesai • Siap ditarik`,
                    amount: `+${rupiah(earned)}`,
                    type: "credit",
                  },
                  ...(current.transactions || []),
                ],
              },
            };
            syncSaldoToServer(sellerKey, nextBal);
          }
        }
        changed = true;
        return { ...o, settledToSeller: true };
      }
      return o;
    });

    if (changed) {
      orders = nextOrders;
      savePersistedState();
    }
  }

  let settled = false;
  const setSettled = createSetter(
    () => settled,
    (value) => {
      settled = value;
    },
  );
  let rating = 0;
  const setRating = createSetter(
    () => rating,
    (value) => {
      rating = value;
    },
  );
  let review = "";
  const setReview = createSetter(
    () => review,
    (value) => {
      review = value;
    },
  );
  let reviewed = false;
  const setReviewed = createSetter(
    () => reviewed,
    (value) => {
      reviewed = value;
    },
  );
  let reason = "Stok fisik rusak";
  const setReason = createSetter(
    () => reason,
    (value) => {
      reason = value;
    },
  );
  let editing = null;
  const setEditing = createSetter(
    () => editing,
    (value) => {
      editing = value;
    },
  );
  let productName = "";
  const setProductName = createSetter(
    () => productName,
    (value) => {
      productName = value;
    },
  );
  let productPrice = "";
  const setProductPrice = createSetter(
    () => productPrice,
    (value) => {
      productPrice = value;
    },
  );
  let productStock = "1";
  const setProductStock = createSetter(
    () => productStock,
    (value) => {
      productStock = value;
    },
  );
  let productCategory = "Alat Kuliah";
  const setProductCategory = createSetter(
    () => productCategory,
    (value) => {
      productCategory = value;
    },
  );
  let productCondition = "Preloved";
  const setProductCondition = createSetter(
    () => productCondition,
    (value) => {
      productCondition = value;
    },
  );
  let productDescription = "";
  const setProductDescription = createSetter(
    () => productDescription,
    (value) => {
      productDescription = value;
    },
  );
  let productCustomImage = null;
  const setProductCustomImage = createSetter(
    () => productCustomImage,
    (value) => {
      productCustomImage = value;
    },
  );
  let withdrawMethod = "Bank Jago";
  const setWithdrawMethod = createSetter(
    () => withdrawMethod,
    (value) => {
      withdrawMethod = value;
    },
  );
  let withdrawAccount = "";
  const setWithdrawAccount = createSetter(
    () => withdrawAccount,
    (value) => {
      withdrawAccount = value;
    },
  );
  let withdrawAccountName = "";
  const setWithdrawAccountName = createSetter(
    () => withdrawAccountName,
    (value) => {
      withdrawAccountName = value;
    },
  );
  let withdrawAmount = "";
  const setWithdrawAmount = createSetter(
    () => withdrawAmount,
    (value) => {
      withdrawAmount = value;
    },
  );

  // Muat katalog barang terbaru dari PostgreSQL saat aplikasi dibuka
  async function syncBarangFromServer() {
    try {
      const res = await fetch(`${API_BASE}/barang`);
      if (!res.ok) return;
      const dbItems = await res.json();
      if (Array.isArray(dbItems) && dbItems.length > 0) {
        const mapped = dbItems.map((item, idx) => ({
          id: item.id,
          name: item.name,
          price: Number(item.price),
          category: item.category || "Alat Kuliah",
          condition: item.condition || "Preloved",
          distance: item.distance || "700 m",
          lat: -6.5892,
          lng: 106.8062,
          image: idx % 4,
          customImage: item.customImage || null,
          stock: Number(item.stock ?? 1),
          seller: item.seller || "Tetangga",
          sellerEmail: item.sellerEmail || "",
          boosted: Boolean(item.boosted),
          description: item.description || "",
        }));
        setProducts(mapped);
      }
    } catch (_) {}
  }

  function Button({ children, variant = "primary", className = "", ...props }) {
    return el("button", { className: `btn btn-${variant} ${className}`, ...props }, children);
  }
  function Field({ label, ...props }) {
    return el("label", { className: "field" }, el("span", null, label), el("input", { ...props }));
  }
  function Select({ label, children, ...props }) {
    return el(
      "label",
      { className: "field" },
      el("span", null, label),
      el("select", { ...props }, children),
    );
  }
  function Textarea({ label, ...props }) {
    return el(
      "label",
      { className: "field" },
      el("span", null, label),
      el("textarea", { rows: 3, ...props }),
    );
  }
  function Title({ children, small = false }) {
    return small
      ? el("h2", { className: "section-title" }, children)
      : el("h1", { className: "page-title" }, children);
  }
  function Badge({ children, tone = "teal" }) {
    return el("span", { className: `badge badge-${tone}` }, children);
  }
  function Notice({ children, error = false }) {
    return el(
      "div",
      { role: error ? "alert" : "status", className: `notice ${error ? "error" : ""}` },
      children,
    );
  }

  const paths = {
    bag: el(
      fragment,
      null,
      el("rect", { x: "4", y: "6", width: "16", height: "15", rx: "4" }),
      el("path", { d: "M8 8V6a4 4 0 0 1 8 0v2M8 12a4 4 0 0 0 8 0" }),
    ),
    home: el(
      fragment,
      null,
      el("path", { d: "m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1Z" }),
    ),
    box: el(
      fragment,
      null,
      el("path", { d: "m12 3 9 5v9l-9 5-9-5V8Zm0 9v10M3 8l9 5 9-5M7 5l10 6" }),
    ),
    plus: el("path", { d: "M12 5v14M5 12h14" }),
    orders: el(
      fragment,
      null,
      el("rect", { x: "5", y: "4", width: "14", height: "18", rx: "3" }),
      el("path", { d: "M9 2h6v4H9zM9 11h6M9 16h4" }),
    ),
    user: el(
      fragment,
      null,
      el("circle", { cx: "12", cy: "8", r: "4" }),
      el("path", { d: "M4 22v-3a8 8 0 0 1 16 0v3" }),
    ),
    pin: el(
      fragment,
      null,
      el("path", { d: "M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 1 1 16 0Z" }),
      el("circle", { cx: "12", cy: "10", r: "2.5" }),
    ),
    search: el(
      fragment,
      null,
      el("circle", { cx: "10.5", cy: "10.5", r: "6.5" }),
      el("path", { d: "m16 16 5 5" }),
    ),
    arrow: el("path", { d: "M4 12h16m-6-6 6 6-6 6" }),
    chevron: el("path", { d: "m9 5 7 7-7 7" }),
    bell: el(
      fragment,
      null,
      el("path", { d: "M18 8a6 6 0 0 0-12 0c0 8-3 8-3 10h18c0-2-3-2-3-10M10 22h4" }),
    ),
    heart: el("path", {
      d: "M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8Z",
    }),
    shirt: el("path", { d: "m8 3-6 4 3 5 3-2v11h8V10l3 2 3-5-6-4a4 4 0 0 1-8 0Z" }),
    camera: el(
      fragment,
      null,
      el("rect", { x: "2", y: "6", width: "20", height: "15", rx: "3" }),
      el("path", { d: "m7 6 2-4h6l2 4" }),
      el("circle", { cx: "12", cy: "13", r: "4" }),
    ),
    chair: el(fragment, null, el("path", { d: "M6 12V3h12v9M4 12h16v6H4zM6 18v4m12-4v4" })),
    backpack: el(
      fragment,
      null,
      el("path", { d: "M6 10a6 6 0 0 1 12 0v9a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2Z" }),
      el("path", { d: "M9 4V3a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v1M9 13h6v5H9z" }),
    ),
    grid: el(
      fragment,
      null,
      el("rect", { x: "3", y: "3", width: "7", height: "7", rx: "2" }),
      el("rect", { x: "14", y: "3", width: "7", height: "7", rx: "2" }),
      el("rect", { x: "3", y: "14", width: "7", height: "7", rx: "2" }),
      el("rect", { x: "14", y: "14", width: "7", height: "7", rx: "2" }),
    ),
    bolt: el("path", { d: "m14 2-10 12h7l-1 8L21 9h-8Z" }),
    shield: el(
      fragment,
      null,
      el("path", { d: "m12 2 9 4v6c0 5-9 10-9 10S3 17 3 12V6Z" }),
      el("path", { d: "m8 12 3 3 5-6" }),
    ),
    check: el("path", { d: "m5 12 4 4L20 5" }),
    close: el("path", { d: "m6 6 12 12M6 18 18 6" }),
    back: el("path", { d: "M20 12H4m6-6-6 6 6 6" }),
    clock: el(
      fragment,
      null,
      el("circle", { cx: "12", cy: "12", r: "9" }),
      el("path", { d: "M12 6v6l4 2" }),
    ),
    wallet: el(
      fragment,
      null,
      el("rect", { x: "3", y: "5", width: "18", height: "16", rx: "3" }),
      el("path", { d: "M3 8V5l15-3v3M16 11h6v6h-6z" }),
    ),
    star: el("path", { d: "m12 2 3 6.3 7 .9-5 5 1.2 7L12 18l-6.2 3.2 1.2-7-5-5 7-.9Z" }),
    edit: el(fragment, null, el("path", { d: "m16 3 5 5-12 12-6 1 1-6ZM13 6l5 5" })),
    trash: el(
      fragment,
      null,
      el("path", { d: "M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7" }),
    ),
    logout: el(fragment, null, el("path", { d: "M9 3H3v18h6M10 12h12m-5-5 5 5-5 5" })),
    copy: el(
      fragment,
      null,
      el("rect", { x: "8", y: "8", width: "13", height: "13", rx: "2" }),
      el("path", { d: "M16 8V3H3v13h5" }),
    ),
    map: el(fragment, null, el("path", { d: "m3 5 6-3 6 3 6-3v17l-6 3-6-3-6 3ZM9 2v17m6-14v17" })),
    filter: el(
      fragment,
      null,
      el("path", { d: "M3 6h18M6 12h12M9 18h6" }),
      el("circle", { cx: "8", cy: "6", r: "2" }),
      el("circle", { cx: "16", cy: "12", r: "2" }),
    ),
    eye: el(
      fragment,
      null,
      el("path", { d: "M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z" }),
      el("circle", { cx: "12", cy: "12", r: "3" }),
    ),
    calendar: el(
      fragment,
      null,
      el("rect", { x: "3", y: "5", width: "18", height: "17", rx: "3" }),
      el("path", { d: "M7 2v6m10-6v6M3 11h18M8 16h2m4 0h2" }),
    ),
    upload: el(
      fragment,
      null,
      el("path", { d: "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" }),
      el("polyline", { points: "17 8 12 3 7 8" }),
      el("line", { x1: "12", y1: "3", x2: "12", y2: "15" }),
    ),
  };

  function Icon({ name, size = 20, className = "" }) {
    return el(
      "svg",
      {
        width: size,
        height: size,
        viewBox: "0 0 24 24",
        fill: "none",
        stroke: "currentColor",
        strokeWidth: "1.7",
        strokeLinecap: "round",
        strokeLinejoin: "round",
        className: className,
        "aria-hidden": "true",
      },
      paths[name].cloneNode(true),
    );
  }

  const categories = [
    { name: "Semua", icon: "grid" },
    { name: "Alat Kuliah", icon: "backpack" },
    { name: "Fashion", icon: "shirt" },
    { name: "Elektronik", icon: "camera" },
    { name: "Rumah", icon: "chair" },
  ];

  // Komponen Photo: pakai foto upload user jika ada, atau fallback sprite bawaan
  function Photo({ product, className = "" }) {
    if (product?.customImage) {
      return el("img", {
        src: product.customImage,
        alt: product.name,
        className: `product-photo custom-uploaded-photo ${className}`,
      });
    }
    return el("div", {
      role: "img",
      "aria-label": product.name,
      className: `product-photo photo-${product.image ?? 0} ${className}`,
    });
  }

  function MapView({ outside = false, selectedPlace = "Gerbang Utama SV IPB Pajajaran", onSelect }) {
    return el(
      "div",
      { className: `map-view ${outside ? "outside" : ""}` },
      el("div", { className: "map-park park-one" }),
      el("div", { className: "map-park park-two" }),
      el("span", { className: "map-label label-one" }, "BOGOR TENGAH"),
      el("span", { className: "map-label label-two" }, "Jl. Pajajaran"),
      el("span", { className: "map-label label-three" }, "SV IPB & Kebun Raya"),
      el("div", { className: "map-radius" }),
      el(
        "div",
        { className: "map-person buyer" },
        el("span", null, "Anda"),
        el("i", null, (name || "U").slice(0, 1).toUpperCase()),
      ),
      el(
        "div",
        { className: "map-person seller" },
        el("span", null, "Penjual"),
        el("i", null, "R"),
      ),
      el(
        Button,
        {
          variant: "ghost",
          className: "map-meet",
          onClick: onSelect,
          "aria-label": "Pilih titik temu",
        },
        el(Icon, { name: "pin", size: 24 }),
        el("span", null, outside ? "Di luar radius" : selectedPlace),
      ),
      el("span", { className: "map-scale" }, "500 m \u2501\u2501\u2501"),
    );
  }

  function detectRealGps(notify, closeAfter = false) {
    if (!navigator.geolocation) {
      setScanning(false);
      setLocated(true);
      locationLabel = "Area SV IPB Pajajaran";
      locationSourceText = "Lokasi default Bogor Tengah • Jawa Barat";
      if (closeAfter) setModal("");
      if (notify) notify("Browser tidak mendukung GPS, memakai lokasi sekitar SV IPB Pajajaran.");
      return;
    }

    setScanning(true);
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        userCoords = { lat: pos.coords.latitude, lng: pos.coords.longitude };
        const nearest = SAFE_COD_POINTS.map((pt) => ({
          ...pt,
          km: calcDistanceKm(userCoords.lat, userCoords.lng, pt.lat, pt.lng),
        })).sort((a, b) => a.km - b.km)[0];

        locationLabel = `Dekat ${nearest.name}`;
        locationSourceText = `GPS Aktif (${formatDistLabel(nearest.km)} ke ${nearest.name})`;

        setProducts((ps) =>
          ps.map((p) => {
            if (typeof p.lat === "number" && typeof p.lng === "number") {
              const km = calcDistanceKm(userCoords.lat, userCoords.lng, p.lat, p.lng);
              return { ...p, distance: formatDistLabel(km) };
            }
            return p;
          }),
        );

        setScanning(false);
        setLocated(true);
        if (closeAfter) setModal("");
        if (notify) {
          notify(`GPS aktif! Titik Safe COD terdekat: ${nearest.name} (${formatDistLabel(nearest.km)})`);
        }
      },
      () => {
        setScanning(false);
        setLocated(true);
        locationLabel = "Area SV IPB Pajajaran";
        locationSourceText = "Lokasi default Bogor Tengah • Jawa Barat";
        if (closeAfter) setModal("");
        if (notify) {
          notify("Izin GPS belum aktif, memakai titik default sekitar SV IPB Pajajaran.");
        }
      },
      { enableHighAccuracy: true, timeout: 8000, maximumAge: 60000 },
    );
  }

  function renderApp() {
    reconcileCompletedOrders();
    expireCurrentPayment = expirePayment;
    const activeSelected = products.find((p) => p.id === selected?.id) || selected || products[0];
    const currentEmail = (email || "").toLowerCase();
    const myWallet = getUserWallet(currentEmail);
    const balance = myWallet.balance;
    const transactions = myWallet.transactions;

    const isOwnSelected =
      loggedIn && currentEmail && activeSelected?.sellerEmail?.toLowerCase() === currentEmail;
    const total =
      paymentType === "boost" ? SUPER_BOOST_FEE : (activeSelected?.price || 0) + ADMIN_FEE;
    const order = orders[activeOrder];

    const myProducts =
      loggedIn && currentEmail
        ? products.filter((p) => p.sellerEmail?.toLowerCase() === currentEmail)
        : [];
    const buyOrders =
      loggedIn && currentEmail
        ? orders.filter((o) => o.buyerEmail?.toLowerCase() === currentEmail)
        : [];
    const sellOrders =
      loggedIn && currentEmail
        ? orders.filter((o) => o.sellerEmail?.toLowerCase() === currentEmail)
        : [];

    // Hitung dana penjualan yang masih tertahan (escrow) selama pesanan belum selesai
    const pendingEscrow = sellOrders
      .filter((o) => !["Selesai", "Ditolak"].includes(o.status))
      .reduce((sum, o) => sum + Number(o.product?.price || 0), 0);

    function notify(message) {
      clearTimeout(toastTimer);
      setToast(message);
      toastTimer = setTimeout(() => setToast(""), 4000);
    }

    function requireAuth(actionText) {
      if (!loggedIn) {
        setScreen("login");
        setError("");
        setModal("");
        notify(`Masuk atau daftar akun dulu untuk ${actionText}.`);
        return false;
      }
      return true;
    }

    function go(next) {
      const protectedScreens = ["favorites", "products", "add", "orders", "wallet", "checkout"];
      if (protectedScreens.includes(next) && !loggedIn) {
        setScreen("login");
        setError("");
        setModal("");
        notify("Silakan masuk atau daftar akun terlebih dahulu.");
        return;
      }
      if (locked && screen === "payment" && !["payment", "verified", "expired"].includes(next)) {
        if (paymentType === "order") {
          setProducts((ps) =>
            ps.map((p) => (p.id === activeSelected.id ? { ...p, stock: p.stock + 1 } : p)),
          );
          notify("Pembayaran ditinggalkan. Kunci stok dilepas, tidak ada dana dipotong.");
        } else {
          notify("Pembayaran Super Boost dibatalkan. Tidak ada dana dipotong.");
        }
        setLocked(false);
        setPaymentType("order");
      }
      setScreen(next);
      setError("");
      setModal("");
      document.querySelector("main")?.scrollTo(0, 0);
      window.scrollTo(0, 0);
    }

    function openProduct(p) {
      setSelected(p);
      go("detail");
    }

    function toggleLike(id) {
      if (!requireAuth("menyimpan barang favorit")) return;
      setLikes((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
    }

    function updateStatus(status) {
      setOrders((prev) => prev.map((o, i) => (i === activeOrder ? { ...o, status } : o)));
    }

    function startPayment() {
      if (!requireAuth("melanjutkan pembayaran")) return;
      const current = products.find((p) => p.id === activeSelected.id);
      if (!current || current.stock < 1) {
        setModal("stock");
        return;
      }
      setPaymentType("order");
      setProducts((ps) =>
        ps.map((p) => (p.id === activeSelected.id ? { ...p, stock: p.stock - 1 } : p)),
      );
      setLocked(true);
      setSeconds(899);
      go("payment");
    }

    function expirePayment() {
      if (locked && paymentType === "order") {
        setProducts((ps) =>
          ps.map((p) => (p.id === activeSelected.id ? { ...p, stock: p.stock + 1 } : p)),
        );
      }
      setLocked(false);
      setPaymentType("order");
      go("expired");
    }

    async function verifyPayment() {
      if (!locked) {
        go(paymentType === "boost" ? "products" : "orders");
        return;
      }
      if (method === "Dompet LokalShop" && balance < total) {
        setError("Saldo tidak mencukupi. Pilih metode pembayaran QRIS.");
        return;
      }
      if (method === "Dompet LokalShop") {
        const nextBalance = Number(balance || 0) - total;
        updateUserWallet(currentEmail, (w) => ({
          balance: nextBalance,
          transactions: [
            {
              title:
                paymentType === "boost"
                  ? `Super Boost: ${activeSelected.name}`
                  : `Pembelian ${activeSelected.name}`,
              subtitle:
                paymentType === "boost"
                  ? "Hari ini • Promosi 7 hari"
                  : "Hari ini • Pembayaran Dompet",
              amount: `-${rupiah(total)}`,
              type: "debit",
            },
            ...(w.transactions || []),
          ],
        }));
        syncSaldoToServer(currentEmail, nextBalance);
      }

      if (paymentType === "boost") {
        setProducts((ps) =>
          ps.map((p) => (p.id === activeSelected.id ? { ...p, boosted: true } : p)),
        );
        setLocked(false);
        setPaymentType("order");
        go("products");
        notify(`Super Boost aktif selama 7 hari untuk ${activeSelected.name}!`);
        return;
      }

      // Sinkronkan stok 0 / Terjual ke database PostgreSQL
      try {
        await fetch(`${API_BASE}/barang/${activeSelected.id}`, {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            name: activeSelected.name,
            description: activeSelected.description || "",
            price: activeSelected.price,
            stock: 0,
            category: activeSelected.category,
            condition: activeSelected.condition || "Preloved",
            customImage: activeSelected.customImage || null,
          }),
        });
      } catch (_) {}

      const newOrder = {
        id: `LS-2026-${String(orders.length + 1).padStart(4, "0")}`,
        product: { ...activeSelected, stock: 0 },
        buyerName: name || "Pengguna LokalShop",
        buyerEmail: currentEmail,
        sellerName: activeSelected.seller,
        sellerEmail: activeSelected.sellerEmail,
        status: "Menunggu Konfirmasi",
        settledToSeller: false,
        place: "Gerbang Utama SV IPB Pajajaran",
        date: new Date(Date.now() + 86400000).toISOString().slice(0, 10),
        time: "16:30",
      };
      setOrders((prev) => [...prev, newOrder]);
      setActiveOrder(orders.length);
      setLocked(false);
      go("verified");
    }

    // LOGIN TERHUBUNG KE DATABASE POSTGRESQL (public.pengguna)
    async function login(e) {
      e.preventDefault();
      const inputEmail = email.trim().toLowerCase();
      if (!inputEmail || !password) {
        setError("Masukkan email dan password akunmu.");
        return;
      }

      setAuthLoading(true);
      setError("");
      try {
        const res = await fetch(`${API_BASE}/auth/login`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email: inputEmail, password }),
        });

        const data = await res.json().catch(() => ({}));
        if (!res.ok) {
          setError(data.message || data.error || "Email atau Password salah");
          setPassword("");
          return;
        }

        const user = data.user || data;
        const resolvedEmail = (user.email || inputEmail).toLowerCase();
        const serverBalance = Number(user.saldo ?? user.balance ?? 0);

        setUserId(user.id ?? null);
        setName(user.nama || user.name || inputEmail.split("@")[0]);
        setEmail(resolvedEmail);

        updateUserWallet(resolvedEmail, (w) => ({
          balance: Math.max(Number(w.balance || 0), serverBalance),
          transactions: w.transactions || [],
        }));

        setLoggedIn(true);
        setPassword("");
        reconcileCompletedOrders();
        go("home");
        notify(`Selamat datang kembali di LokalShop, ${user.nama || user.name || "Tetangga"}!`);
      } catch (err) {
        setError("Gagal terhubung ke server Spring Boot. Pastikan backend berjalan.");
      } finally {
        setAuthLoading(false);
      }
    }

    // REGISTER TERHUBUNG KE DATABASE POSTGRESQL (public.pengguna) DENGAN SALDO Rp 0
    async function register(e) {
      e.preventDefault();
      const cleanName = name.trim();
      const cleanEmail = email.trim().toLowerCase();
      if (!cleanName || !cleanEmail.includes("@") || password.length < 6) {
        setError("Lengkapi nama, email valid, dan password minimal 6 karakter.");
        return;
      }

      setAuthLoading(true);
      setError("");
      try {
        const res = await fetch(`${API_BASE}/auth/register`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            nama: cleanName,
            email: cleanEmail,
            password,
            saldo: 0,
          }),
        });

        const data = await res.json().catch(() => ({}));
        if (!res.ok) {
          setError(data.message || data.error || "Email sudah digunakan, silakan Masuk");
          return;
        }

        const user = data.user || data;
        setUserId(user.id ?? null);
        setName(user.nama || user.name || cleanName);
        setEmail(user.email || cleanEmail);
        updateUserWallet(cleanEmail, () => ({ balance: 0, transactions: [] }));
        setLoggedIn(true);
        setPassword("");
        go("home");
        notify("Akun berhasil dibuat!");
      } catch (err) {
        setError("Gagal terhubung ke server Spring Boot. Pastikan backend berjalan.");
      } finally {
        setAuthLoading(false);
      }
    }

    async function handleImageFileChange(e) {
      const file = e.target.files?.[0];
      if (!file) return;
      if (!file.type.startsWith("image/")) {
        setError("File harus berupa gambar (JPG, PNG, WEBP).");
        return;
      }
      try {
        const dataUrl = await readAndCompressImage(file);
        setProductCustomImage(dataUrl);
        setError("");
        notify("Foto produk berhasil dimuat!");
      } catch (_) {
        setError("Gagal memproses foto produk. Coba pilih file gambar lain.");
      }
    }

    async function saveProduct(e) {
      e.preventDefault();
      if (!requireAuth("menambahkan produk")) return;
      if (!productCustomImage) {
        setError("Foto barang wajib diunggah terlebih dahulu.");
        return;
      }
      if (!productName.trim() || Number(productPrice) <= 0 || Number(productStock) < 0) {
        setError("Lengkapi nama, harga, dan stok produk dengan benar.");
        return;
      }

      const payload = {
        name: productName.trim(),
        description: productDescription.trim(),
        price: Number(productPrice),
        stock: Number(productStock),
        category: productCategory,
        condition: productCondition,
        customImage: productCustomImage,
        seller: name,
        sellerEmail: currentEmail,
      };

      try {
        if (editing) {
          const res = await fetch(`${API_BASE}/barang/${editing}`, {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload),
          });
          if (!res.ok) {
            const err = await res.json().catch(() => ({}));
            setError(err.message || "Gagal memperbarui produk");
            return;
          }
        } else {
          const res = await fetch(`${API_BASE}/barang`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload),
          });
          if (!res.ok) {
            const err = await res.json().catch(() => ({}));
            setError(err.message || "Gagal menyimpan produk");
            return;
          }
        }
        await syncBarangFromServer();
        setProductCustomImage(null);
        go("products");
        notify(editing ? "Produk berhasil diperbarui" : "Produk berhasil disimpan");
      } catch (_) {
        setError("Gagal terhubung ke server Spring Boot.");
      }
    }

    function editProduct(p) {
      if (!requireAuth("mengelola produk jualan")) return;
      if (p && p.sellerEmail?.toLowerCase() !== currentEmail) {
        notify("Kamu hanya bisa mengubah produk milikmu sendiri.");
        return;
      }
      setEditing(p?.id ?? null);
      setProductName(p?.name ?? "");
      setProductDescription(p?.description ?? "");
      setProductPrice(p ? String(p.price) : "");
      setProductStock(String(p?.stock ?? 1));
      setProductCategory(p?.category ?? "Alat Kuliah");
      setProductCondition(p?.condition ?? "Preloved");
      setProductCustomImage(p?.customImage ?? null);
      go("add");
    }

    function handleWithdrawSubmit(e) {
      e.preventDefault();
      const amt = Number(withdrawAmount);
      if (!withdrawAccount.trim() || !withdrawAccountName.trim()) {
        setError("Lengkapi nomor rekening/HP dan nama pemilik rekening.");
        return;
      }
      if (amt < 10000 || amt > balance) {
        setError("Nominal penarikan minimal Rp 10.000 dan tidak melebihi saldo tersedia.");
        return;
      }
      const nextBalance = Number(balance || 0) - amt;
      updateUserWallet(currentEmail, (w) => ({
        balance: nextBalance,
        transactions: [
          {
            title: `Tarik Dana ke ${withdrawMethod}`,
            subtitle: `${withdrawAccount} (${withdrawAccountName})`,
            amount: `-${rupiah(amt)}`,
            type: "debit",
          },
          ...(w.transactions || []),
        ],
      }));
      syncSaldoToServer(currentEmail, nextBalance);
      setWithdrawAccount("");
      setWithdrawAmount("");
      setError("");
      setModal("");
      notify(`Penarikan ${rupiah(amt)} ke ${withdrawMethod} berhasil diproses!`);
    }

    const filtered = products
      .filter(
        (p) =>
          p.stock > 0 &&
          (category === "Semua" || p.category === category) &&
          p.name.toLowerCase().includes(query.toLowerCase()) &&
          (parseFloat(p.distance.replace(",", ".")) <= Number(radius) || p.distance.endsWith(" m")),
      )
      .sort((a, b) => (b.boosted ? 1 : 0) - (a.boosted ? 1 : 0));

    const navItems = [
      { name: "Beranda", icon: "home", target: "home" },
      { name: "Produk", icon: "box", target: "products" },
      { name: "Jual", icon: "plus", target: "add" },
      { name: "Pesanan", icon: "orders", target: "orders" },
      { name: "Profil", icon: "user", target: "profile" },
    ];

    function ProductCard({ p }) {
      const isMine = loggedIn && currentEmail && p.sellerEmail?.toLowerCase() === currentEmail;
      return el(
        "article",
        { className: `product-card ${p.boosted ? "is-boosted-card" : ""}` },
        el(
          "div",
          { className: "product-image-wrap" },
          el(
            Button,
            {
              variant: "ghost",
              className: "photo-button",
              onClick: () => openProduct(p),
              "aria-label": `Lihat ${p.name}`,
            },
            el(Photo, { product: p }),
          ),
          p.boosted &&
            el(
              "span",
              { className: "boost-tag boost-tag-loud" },
              el(Icon, { name: "bolt", size: 13 }),
              " SUPER",
            ),
          el(
            Button,
            {
              variant: "ghost",
              className: `favorite ${likes.includes(p.id) ? "is-liked" : ""}`,
              onClick: () => toggleLike(p.id),
              "aria-label": likes.includes(p.id) ? "Hapus favorit" : "Tambah favorit",
            },
            el(Icon, { name: "heart", size: 18 }),
          ),
          el(
            "span",
            { className: "distance-tag" },
            el(Icon, { name: "pin", size: 11 }),
            p.distance,
          ),
        ),
        el(
          Button,
          { variant: "ghost", className: "product-info", onClick: () => openProduct(p) },
          el(
            "span",
            { className: "product-condition" },
            p.condition || "Preloved - Seperti Baru",
            isMine ? " • Barangmu" : "",
          ),
          el("strong", null, p.name),
          el("span", { className: "product-price" }, rupiah(p.price)),
          el(
            "span",
            { className: "product-footer" },
            el(
              "span",
              { className: p.stock ? "stock" : "sold" },
              el("i", null),
              p.stock ? "Tersedia" : "Stok habis",
            ),
            el("span", null, p.seller),
          ),
        ),
      );
    }

    const pageHeading = (title, subtitle) =>
      el(
        "div",
        { className: "page-heading" },
        el(
          Button,
          {
            variant: "secondary",
            className: "back-button",
            onClick: () =>
              go(
                ["checkout", "detail"].includes(screen)
                  ? "home"
                  : screen === "add"
                    ? "products"
                    : "profile",
              ),
            "aria-label": "Kembali",
          },
          el(Icon, { name: "back" }),
        ),
        el(
          "div",
          null,
          el(Title, null, title),
          subtitle && el("p", { className: "muted" }, subtitle),
        ),
      );

    const currentMeetPoint =
      SAFE_COD_POINTS.find((pt) => pt.name === place) || SAFE_COD_POINTS[0];
    const buyerDistKm = calcDistanceKm(
      userCoords.lat,
      userCoords.lng,
      currentMeetPoint.lat,
      currentMeetPoint.lng,
    );

    return el(
      "div",
      { className: "app" },
      el(
        "header",
        { className: "topbar" },
        el(
          "div",
          { className: "topbar-inner" },
          el(
            Button,
            {
              variant: "ghost",
              className: "brand",
              onClick: () => go("home"),
              "aria-label": "LokalShop beranda",
            },
            el("span", { className: "brand-mark" }, el(Icon, { name: "bag", size: 21 })),
            el("span", null, "LokalShop", el("span", { className: "brand-dot" }, ".")),
          ),
          el(
            Button,
            { variant: "ghost", className: "location-pill", onClick: () => setModal("location") },
            el(Icon, { name: "pin", size: 13 }),
            el(
              "span",
              null,
              located ? locationLabel : "Bogor Tengah",
              " ",
              el("b", null, "\u2022 ", radius, " km"),
            ),
            el("span", { className: "down-chevron" }, "\u2304"),
          ),
          el(
            "div",
            { className: "header-actions" },
            el(
              Button,
              {
                variant: "ghost",
                className: "icon-button notification-button",
                onClick: () => setModal("notifications"),
                "aria-label": "Notifikasi",
              },
              el(Icon, { name: "bell" }),
              el("i", null),
            ),
            el(
              Button,
              {
                variant: "ghost",
                className: "icon-button desktop-favorite",
                onClick: () => go("favorites"),
                "aria-label": "Favorit",
              },
              el(Icon, { name: "heart" }),
            ),
          ),
        ),
      ),
      el(
        "main",
        { className: `main screen-${screen}` },
        screen === "home" &&
          el(
            fragment,
            null,
            el(
              "div",
              { className: "welcome-row" },
              el(
                "div",
                null,
                el("span", { className: "eyebrow" }, "DEKAT KAMPUS & KOS, BANYAK CERITA"),
                el(
                  Title,
                  null,
                  "Temukan harta",
                  el("br", { className: "mobile-break" }),
                  " di sekitarmu",
                  el("span", { className: "teal" }, "."),
                ),
                el("p", { className: "muted" }, "Barang baru & preloved terdekat. Ketemuan Safe COD."),
              ),
              el(
                "div",
                { className: "welcome-pin" },
                el(Icon, { name: "pin", size: 27 }),
                el("span", null, "LOKAL", el("br", null), el("b", null, "LEBIH DEKAT")),
              ),
            ),
            el(
              "div",
              { className: "search-row" },
              el(
                "div",
                { className: "search-input" },
                el(Icon, { name: "search" }),
                el("input", {
                  "aria-label": "Cari produk",
                  placeholder: "Cari kalkulator, jaket, lampu belajar...",
                  value: query,
                  onChange: (e) => setQuery(e.target.value),
                }),
                query &&
                  el(
                    Button,
                    {
                      variant: "ghost",
                      className: "clear-search",
                      onClick: () => setQuery(""),
                      "aria-label": "Hapus pencarian",
                    },
                    el(Icon, { name: "close", size: 16 }),
                  ),
              ),
              el(
                Button,
                {
                  variant: "secondary",
                  className: "filter-button",
                  onClick: () => setModal("filter"),
                  "aria-label": "Filter pencarian",
                },
                el(Icon, { name: "filter" }),
              ),
            ),
            !query &&
              el(
                "section",
                { className: "promo-banner promo-banner-loud" },
                el(
                  "div",
                  { className: "promo-content" },
                  el(
                    "span",
                    { className: "promo-eyebrow promo-eyebrow-loud" },
                    el(Icon, { name: "bolt", size: 14 }),
                    " LOKALSHOP SUPER BOOST • PRIORITAS UTAMA",
                  ),
                  el(
                    Title,
                    { small: true },
                    "Barangmu bagus.",
                    el("br", null),
                    "Biar tetangga tahu duluan!",
                  ),
                  el("p", null, "Tampil di barisan teratas pencarian radius 5 km dengan badge menyala."),
                  el(
                    Button,
                    {
                      variant: "mint",
                      className: "promo-cta-loud",
                      onClick: () => {
                        if (!requireAuth("menggunakan Super Boost")) return;
                        go("products");
                      },
                    },
                    el(Icon, { name: "bolt", size: 16 }),
                    " Coba Super Boost Sekarang ",
                    el(Icon, { name: "arrow", size: 16 }),
                  ),
                ),
                el(
                  "div",
                  { className: "promo-art", "aria-hidden": "true" },
                  el("div", { className: "orbit orbit-one" }),
                  el("div", { className: "orbit orbit-two" }),
                  el("span", { className: "art-spark spark-one" }, "\u2727"),
                  el("span", { className: "art-spark spark-two" }, "\u2727"),
                  el("div", { className: "art-bag bag-back" }, el(Icon, { name: "bag", size: 58 })),
                  el(
                    "div",
                    { className: "art-bag bag-front" },
                    el(Icon, { name: "bag", size: 60 }),
                  ),
                  el("span", { className: "art-pin" }, el(Icon, { name: "pin", size: 25 })),
                  el("div", { className: "art-label" }, el("span", null), " 3x Lebih cepat laku!"),
                ),
              ),
            el(
              "section",
              { className: "categories", "aria-label": "Kategori" },
              categories.map((c) =>
                el(
                  Button,
                  {
                    key: c.name,
                    variant: "ghost",
                    className: `category ${category === c.name ? "active" : ""}`,
                    onClick: () => setCategory(c.name),
                  },
                  el("span", { className: "category-icon" }, el(Icon, { name: c.icon, size: 24 })),
                  el("span", null, c.name),
                ),
              ),
            ),
            el(
              "section",
              { className: "discovery" },
              el(
                "div",
                { className: "section-heading" },
                el(
                  "div",
                  null,
                  el(Title, { small: true }, query ? "Hasil pencarian" : "Dekat kamu"),
                  el(
                    "p",
                    { className: "muted" },
                    el("span", { className: "live-dot" }),
                    located ? "GPS diperbarui • " : "",
                    "Pilihan menarik dalam radius ",
                    radius,
                    " km",
                  ),
                ),
                el(
                  Button,
                  {
                    variant: "ghost",
                    className: "text-link",
                    onClick: () => {
                      setCategory("Semua");
                      setQuery("");
                      setModal("filter");
                    },
                  },
                  "Lihat semua ",
                  el(Icon, { name: "arrow", size: 15 }),
                ),
              ),
              el(
                "div",
                { className: "quick-filters" },
                el(Badge, null, el(Icon, { name: "pin", size: 11 }), " Paling dekat"),
                el(
                  Button,
                  {
                    variant: "ghost",
                    className: "quick-chip",
                    onClick: () => {
                      setProducts((ps) => [...ps].sort((a, b) => a.price - b.price));
                      notify("Diurutkan dari harga terendah");
                    },
                  },
                  "Harga terendah",
                ),
              ),
              el(
                "div",
                { className: "product-grid" },
                filtered.map((p) => el(ProductCard, { key: p.id, p: p })),
              ),
              !filtered.length &&
                el(
                  "div",
                  { className: "empty-state" },
                  el(Icon, { name: "search", size: 40 }),
                  el(Title, { small: true }, "Belum ketemu, nih."),
                  el("p", null, "Coba kata kunci lain atau perluas radiusmu."),
                  el(
                    Button,
                    {
                      onClick: () => {
                        setCategory("Semua");
                        setQuery("");
                        setRadius("5");
                      },
                    },
                    "Lihat semua produk",
                  ),
                ),
            ),
            el(
              "div",
              { className: "trust-footer" },
              el(Icon, { name: "shield", size: 17 }),
              el("span", null, "Dekat jaraknya. Aman transaksinya."),
              el("span", { className: "tiny-dot" }),
              " LokalShop",
            ),
          ),

        screen === "favorites" &&
          el(
            fragment,
            null,
            pageHeading("Favorit kamu", "Simpan dulu, temukan lagi nanti."),
            el(
              "div",
              { className: "product-grid" },
              products
                .filter((p) => likes.includes(p.id))
                .map((p) => el(ProductCard, { key: p.id, p: p })),
            ),
            !likes.length &&
              el(
                "div",
                { className: "empty-state" },
                el(Icon, { name: "heart", size: 40 }),
                el("p", null, "Belum ada favorit. Ketuk hati pada produk yang kamu suka."),
                el(Button, { onClick: () => go("home") }, "Jelajahi produk"),
              ),
          ),

        screen === "detail" &&
          el(
            fragment,
            null,
            pageHeading("Detail produk"),
            el(
              "div",
              { className: "detail-layout" },
              el(
                "div",
                { className: "detail-photo" },
                el(Photo, { product: activeSelected }),
                el(
                  Button,
                  {
                    variant: "secondary",
                    className: `favorite ${likes.includes(activeSelected.id) ? "is-liked" : ""}`,
                    onClick: () => toggleLike(activeSelected.id),
                    "aria-label": "Simpan favorit",
                  },
                  el(Icon, { name: "heart" }),
                ),
                el("span", { className: "photo-count" }, "1 / 1 foto"),
              ),
              el(
                "div",
                { className: "detail-content" },
                el(
                  "div",
                  { className: "row-between" },
                  el(Badge, null, activeSelected.condition || "Preloved - Seperti Baru"),
                  activeSelected.boosted
                    ? el(
                        "span",
                        { className: "boost-tag boost-tag-loud inline-boost" },
                        el(Icon, { name: "bolt", size: 12 }),
                        " SUPER",
                      )
                    : el(
                        Badge,
                        { tone: "orange" },
                        el(Icon, { name: "shield", size: 12 }),
                        " Safe COD",
                      ),
                ),
                el(Title, null, activeSelected.name),
                el("div", { className: "detail-price" }, rupiah(activeSelected.price)),
                el(
                  "p",
                  { className: "muted" },
                  el(Icon, { name: "pin", size: 14 }),
                  " ",
                  activeSelected.distance,
                  " dari lokasimu \u2022 Bogor Tengah",
                ),
                el(
                  "div",
                  { className: "detail-stats" },
                  el(
                    "span",
                    null,
                    "Kondisi",
                    el("strong", null, activeSelected.condition || "Preloved"),
                  ),
                  el(
                    "span",
                    null,
                    "Stok barang",
                    el(
                      "strong",
                      null,
                      products.find((p) => p.id === activeSelected.id)?.stock ?? 0,
                      " tersedia",
                    ),
                  ),
                  el("span", null, "Kategori", el("strong", null, activeSelected.category)),
                ),
                el(Title, { small: true }, "Tentang barang ini"),
                el(
                  "p",
                  { className: "description" },
                  activeSelected.description ||
                    "Barang terawat siap pakai. Kondisi sesuai deskripsi, silakan cek langsung saat ketemuan Safe COD.",
                ),
                el(
                  "div",
                  { className: "seller-card" },
                  el("span", { className: "avatar" }, activeSelected.seller.slice(0, 1)),
                  el(
                    "div",
                    null,
                    el("strong", null, activeSelected.seller, isOwnSelected ? " (Kamu)" : ""),
                    el(
                      "span",
                      { className: "muted" },
                      el(Icon, { name: "star", size: 12 }),
                      " 4,9 \u2022 Penjual terverifikasi",
                    ),
                  ),
                  el(Icon, { name: "shield" }),
                ),
                el(
                  Notice,
                  null,
                  el(Icon, { name: "shield", size: 19 }),
                  el(
                    "span",
                    null,
                    el("b", null, "COD aman, hati tenang"),
                    el("br", null),
                    "Dana disimpan LokalShop sampai barang diterima.",
                  ),
                ),
                isOwnSelected
                  ? el(
                      Button,
                      {
                        variant: "secondary",
                        className: "full",
                        onClick: () => editProduct(activeSelected),
                      },
                      el(Icon, { name: "edit", size: 17 }),
                      " Ubah Produk Ini",
                    )
                  : el(
                      Button,
                      {
                        className: "full",
                        onClick: () => {
                          if (!requireAuth("membuat pesanan")) return;
                          if ((products.find((p) => p.id === activeSelected.id)?.stock ?? 0) < 1)
                            setModal("stock");
                          else go("checkout");
                        },
                      },
                      "Buat Pesanan ",
                      el(Icon, { name: "arrow", size: 17 }),
                    ),
              ),
            ),
          ),

        screen === "checkout" &&
          el(
            "div",
            { className: "flow-container" },
            pageHeading("Checkout", "Satu langkah lebih dekat ke barang incaran."),
            el(
              "div",
              { className: "stepper" },
              el("span", { className: "active" }, "1 ", el("b", null, "Pesanan")),
              el("i", null),
              el("span", null, "2 ", el("b", null, "Pembayaran")),
              el("i", null),
              el("span", null, "3 ", el("b", null, "COD")),
            ),
            el(
              "section",
              { className: "surface" },
              el(Title, { small: true }, "Ringkasan pesanan"),
              el(
                "div",
                { className: "mini-product" },
                el(Photo, { product: activeSelected }),
                el(
                  "div",
                  null,
                  el("strong", null, activeSelected.name),
                  el(
                    "p",
                    { className: "muted" },
                    `${activeSelected.condition || "Preloved"} • 1 barang`,
                  ),
                  el("b", { className: "teal" }, rupiah(activeSelected.price)),
                ),
              ),
              el("div", { className: "divider" }),
              el(
                "div",
                { className: "summary-line" },
                el("span", null, "Subtotal"),
                el("b", null, rupiah(activeSelected.price)),
              ),
              el(
                "div",
                { className: "summary-line" },
                el("span", null, "Biaya layanan"),
                el("b", null, rupiah(ADMIN_FEE)),
              ),
              el(
                "div",
                { className: "summary-line total" },
                el("strong", null, "Total pembayaran"),
                el("strong", null, rupiah(total)),
              ),
            ),
            el(
              "section",
              { className: "surface" },
              el(Title, { small: true }, "Metode pembayaran"),
              ["E-wallet / QRIS", "Dompet LokalShop"].map((m, i) =>
                el(
                  Button,
                  {
                    key: m,
                    variant: "ghost",
                    className: `payment-option ${method === m ? "selected" : ""}`,
                    onClick: () => setMethod(m),
                  },
                  el(
                    "span",
                    { className: "method-icon" },
                    el(Icon, { name: i === 0 ? "grid" : "wallet" }),
                  ),
                  el(
                    "span",
                    null,
                    el("strong", null, m),
                    el(
                      "small",
                      null,
                      i === 0
                        ? "Scan QRIS dari GoPay, OVO, DANA, ShopeePay, atau Mobile Banking"
                        : `Saldo tersedia ${rupiah(balance)}`,
                    ),
                  ),
                  el("i", { className: "radio" }),
                ),
              ),
            ),
            el(
              Notice,
              null,
              el(Icon, { name: "shield" }),
              el("span", null, "Stok dikunci selama 15 menit setelah kamu melanjutkan pembayaran."),
            ),
            el(
              Button,
              { className: "full", onClick: startPayment },
              "Bayar ",
              rupiah(total),
              " ",
              el(Icon, { name: "arrow", size: 17 }),
            ),
            el(
              "p",
              { className: "fine-print" },
              "Dana disimpan aman oleh LokalShop hingga transaksi COD selesai.",
            ),
          ),

        screen === "payment" &&
          el(
            "div",
            { className: "flow-container" },
            pageHeading(
              paymentType === "boost" ? "Pembayaran Super Boost" : "Selesaikan pembayaran",
            ),
            el(
              "div",
              { className: "surface payment-panel" },
              el(
                Badge,
                { tone: "orange" },
                el(Icon, { name: "clock", size: 14 }),
                " Selesaikan dalam",
                " ",
                String(Math.floor(seconds / 60)).padStart(2, "0"),
                ":",
                String(seconds % 60).padStart(2, "0"),
              ),
              el("p", { className: "muted" }, "Total pembayaran"),
              el("div", { className: "detail-price" }, rupiah(total)),
              el("span", { className: "muted" }, method),
              method === "E-wallet / QRIS"
                ? el(
                    fragment,
                    null,
                    el("div", { className: "qris-title" }, "QRIS ", el("span", null, "LOKALSHOP")),
                    el(
                      "div",
                      { className: "qr-code", "aria-label": "Kode QRIS LokalShop" },
                      el(
                        "svg",
                        { viewBox: "0 0 29 29" },
                        Array.from({ length: 841 }, (_, i) => {
                          const x = i % 29,
                            y = Math.floor(i / 29);
                          const finder = (ox, oy) =>
                            x >= ox &&
                            x < ox + 7 &&
                            y >= oy &&
                            y < oy + 7 &&
                            (x === ox ||
                              x === ox + 6 ||
                              y === oy ||
                              y === oy + 6 ||
                              (x >= ox + 2 && x <= ox + 4 && y >= oy + 2 && y <= oy + 4));
                          return finder(0, 0) ||
                            finder(22, 0) ||
                            finder(0, 22) ||
                            ((x > 7 || y > 7) &&
                              (x < 21 || y > 7) &&
                              (x > 7 || y < 21) &&
                              (x * y + x + y * 7) % 5 < 2)
                            ? el("rect", { key: i, x: x, y: y, width: "1", height: "1" })
                            : null;
                        }),
                      ),
                    ),
                    el("p", { className: "muted" }, "Scan QRIS dengan aplikasi pembayaran favoritmu"),
                  )
                : el(
                    "div",
                    { className: "virtual-account" },
                    el(Icon, { name: "wallet", size: 36 }),
                    el("p", null, "Pembayaran Dompet LokalShop"),
                    el("strong", null, rupiah(balance)),
                  ),
              el(
                Button,
                {
                  variant: "secondary",
                  className: "full",
                  onClick: () => copyPaymentValue(String(total), notify),
                },
                " ",
                el(Icon, { name: "copy", size: 16 }),
                " Salin Nominal",
              ),
              el("div", { className: "divider" }),
              el(
                Notice,
                null,
                el(Icon, { name: "shield" }),
                el(
                  "span",
                  null,
                  paymentType === "boost"
                    ? `Super Boost untuk ${activeSelected.name} langsung aktif 7 hari setelah konfirmasi.`
                    : "Stok berhasil dikunci. Dana ditahan aman hingga barang diterima saat COD.",
                ),
              ),
              error && el(Notice, { error: true }, error),
              el(
                Button,
                { className: "full", onClick: verifyPayment },
                "Konfirmasi Pembayaran ",
                el(Icon, { name: "arrow", size: 17 }),
              ),
            ),
          ),

        screen === "verified" &&
          el(
            "div",
            { className: "flow-container result-screen" },
            el("div", { className: "result-icon" }, el(Icon, { name: "check", size: 42 })),
            el(Badge, null, "PEMBAYARAN BERHASIL"),
            el(Title, null, "Pembayaran Terverifikasi"),
            el(
              "p",
              { className: "muted" },
              "Yeay, pembayaranmu sudah kami terima!",
              el("br", null),
              "Dana disimpan aman oleh LokalShop dan akan masuk ke Dompet Penjual setelah COD selesai.",
            ),
            el(
              "div",
              { className: "surface" },
              el(
                "div",
                { className: "summary-line" },
                el("span", null, "Total dibayar"),
                el("strong", null, rupiah(total)),
              ),
              el(
                "div",
                { className: "summary-line" },
                el("span", null, "Status"),
                el(Badge, { tone: "orange" }, "Menunggu Konfirmasi"),
              ),
            ),
            el(
              Button,
              {
                className: "full",
                onClick: () => {
                  setOrderView("Pembelian");
                  go("orders");
                },
              },
              "Lihat Pesanan ",
              el(Icon, { name: "arrow", size: 17 }),
            ),
            el(Button, { variant: "ghost", onClick: () => go("home") }, "Kembali ke Beranda"),
          ),

        screen === "expired" &&
          el(
            "div",
            { className: "flow-container result-screen" },
            el("div", { className: "result-icon orange" }, el(Icon, { name: "clock", size: 42 })),
            el(Title, null, "Waktu Pembayaran Habis"),
            el("p", { className: "muted" }, "Pesanan dibatalkan otomatis dan stok dikembalikan"),
            el(
              Notice,
              null,
              "Kamu belum dikenakan biaya apa pun. Barang masih bisa dipesan kembali jika tersedia.",
            ),
            el(Button, { className: "full", onClick: () => go("home") }, "Kembali ke Beranda"),
          ),

        screen === "meetup" &&
          el(
            "div",
            { className: "flow-container" },
            pageHeading("Ajukan Pertemuan", "Ketemuan dekat, transaksi lebih nyaman."),
            el(
              Notice,
              null,
              el(Icon, { name: "shield" }),
              el(
                "span",
                null,
                "Pilih titik Safe COD publik yang aman, ramai, dan dalam radius maksimal 5 km.",
              ),
            ),
            el(MapView, {
              outside: outside,
              selectedPlace: place,
              onSelect: () => {
                setPlace("Gerbang Utama SV IPB Pajajaran");
                setOutside(false);
              },
            }),
            el(
              "section",
              { className: "surface" },
              el(
                Select,
                {
                  label: "Titik temu Safe COD",
                  value: place,
                  onChange: (e) => {
                    const chosen = e.target.value;
                    setPlace(chosen);
                    const pt = SAFE_COD_POINTS.find((x) => x.name === chosen);
                    const km = pt
                      ? calcDistanceKm(userCoords.lat, userCoords.lng, pt.lat, pt.lng)
                      : 1.5;
                    setOutside(km > 5 || chosen === "Sentul City");
                  },
                },
                SAFE_COD_POINTS.map((pt) => el("option", { key: pt.name }, pt.name)),
              ),
              el(
                "div",
                { className: "distance-metrics" },
                el(
                  "span",
                  null,
                  el("i", { className: "live-dot" }),
                  " Dari Pembeli: ",
                  el("b", null, formatDistLabel(buyerDistKm)),
                ),
                el(
                  "span",
                  null,
                  el("i", { className: "live-dot orange-dot" }),
                  " Dari Penjual:",
                  " ",
                  el("b", null, outside ? "7,5 km" : "1,2 km"),
                ),
              ),
              outside &&
                el(
                  Notice,
                  { error: true },
                  "Lokasi pertemuan melebihi batas radius maksimal yang diizinkan (5 km)",
                ),
              el(
                "div",
                { className: "two-fields" },
                el(Field, {
                  label: "Tanggal pertemuan",
                  type: "date",
                  min: new Date().toISOString().slice(0, 10),
                  value: date,
                  onChange: (e) => setDate(e.target.value),
                }),
                el(Field, {
                  label: "Waktu (WIB)",
                  type: "time",
                  value: time,
                  onChange: (e) => setTime(e.target.value),
                }),
              ),
            ),
            error && el(Notice, { error: true }, error),
            el(
              Button,
              {
                className: "full",
                onClick: () => {
                  if (outside) {
                    setError("Lokasi pertemuan melebihi batas radius maksimal yang diizinkan");
                    return;
                  }
                  if (!date || !time || date < new Date().toISOString().slice(0, 10)) {
                    setError("Pilih tanggal dan waktu pertemuan yang valid.");
                    return;
                  }
                  setOrders((prev) =>
                    prev.map((o, i) =>
                      i === activeOrder
                        ? { ...o, status: "Jadwal COD Disepakati", place, date, time }
                        : o,
                    ),
                  );
                  go("orders");
                  notify("Pengajuan titik temu Safe COD berhasil dikirim");
                },
              },
              "Kirim Pengajuan ",
              el(Icon, { name: "arrow", size: 17 }),
            ),
            el(
              "p",
              { className: "fine-print" },
              "Periksa kondisi barang bersama sebelum konfirmasi penerimaan.",
            ),
          ),

        screen === "products" &&
          el(
            fragment,
            null,
            pageHeading("Produk Saya", "Kelola barang jualan milik akunmu sendiri."),
            el(
              "div",
              { className: "seller-overview" },
              el(
                "div",
                null,
                el("span", { className: "muted" }, "Produk aktif"),
                el("strong", null, myProducts.filter((p) => p.stock > 0).length),
              ),
              el(
                "div",
                null,
                el("span", { className: "muted" }, "Total barangmu"),
                el("strong", null, myProducts.length),
              ),
              el(
                Button,
                { onClick: () => editProduct() },
                el(Icon, { name: "plus", size: 17 }),
                " Tambah Produk",
              ),
            ),
            el(
              "div",
              { className: "seller-tools" },
              el(Badge, null, "Milik ", name, " (", myProducts.length, ")"),
              el(
                Button,
                {
                  variant: "ghost",
                  onClick: () => {
                    setOrderView("Penjualan");
                    go("orders");
                  },
                  className: "text-link",
                },
                "Pesanan Masuk ",
                el(Icon, { name: "arrow", size: 16 }),
              ),
            ),
            !myProducts.length
              ? el(
                  "div",
                  { className: "empty-state" },
                  el(Icon, { name: "box", size: 40 }),
                  el(Title, { small: true }, "Belum ada barang jualan."),
                  el("p", null, "Yuk, pasang barang kuliah atau kos yang masih layak pakai!"),
                  el(Button, { onClick: () => editProduct() }, "Pasang Barang Pertama"),
                )
              : el(
                  "div",
                  { className: "management-grid" },
                  myProducts.map((p) =>
                    el(
                      "section",
                      { className: "surface management-card", key: p.id },
                      el(
                        "div",
                        { className: "row-between" },
                        el(
                          Badge,
                          { tone: p.stock ? "teal" : "gray" },
                          p.stock ? "AKTIF DIJUAL" : "STOK HABIS",
                        ),
                        p.boosted &&
                          el(
                            "span",
                            { className: "boost-tag boost-tag-loud inline-boost" },
                            el(Icon, { name: "bolt", size: 11 }),
                            " SUPER",
                          ),
                      ),
                      el(
                        "div",
                        { className: "mini-product" },
                        el(Photo, { product: p }),
                        el(
                          "div",
                          null,
                          el("strong", null, p.name),
                          el("p", { className: "teal" }, el("b", null, rupiah(p.price))),
                          el(
                            "span",
                            { className: "muted" },
                            `${p.condition || "Preloved"} • Stok ${p.stock}`,
                          ),
                        ),
                      ),
                      el(
                        "div",
                        { className: "management-actions" },
                        el(
                          Button,
                          {
                            variant: "secondary",
                            onClick: () => {
                              setSelected(p);
                              setModal("boost");
                            },
                          },
                          el(Icon, { name: "bolt", size: 13 }),
                          " Promosikan",
                        ),
                        el(
                          Button,
                          { variant: "secondary", onClick: () => editProduct(p) },
                          el(Icon, { name: "edit", size: 13 }),
                          " Ubah",
                        ),
                        el(
                          Button,
                          {
                            variant: "ghost",
                            className: "danger-text",
                            onClick: () => {
                              setSelected(p);
                              setModal("delete");
                            },
                            "aria-label": `Hapus ${p.name}`,
                          },
                          el(Icon, { name: "trash", size: 17 }),
                        ),
                      ),
                    ),
                  ),
                ),
          ),

        screen === "add" &&
          el(
            "div",
            { className: "flow-container" },
            pageHeading(
              editing ? "Ubah Produk" : "Jual barangmu",
              "Kasih barang baikmu kesempatan kedua.",
            ),
            el(
              "form",
              { className: "surface form-stack", onSubmit: saveProduct },
              el(
                "div",
                {
                  style: {
                    border: "2px dashed #cbd5e1",
                    borderRadius: "16px",
                    backgroundColor: "#f8fafc",
                    minHeight: "170px",
                    display: "flex",
                    flexDirection: "column",
                    alignItems: "center",
                    justifyContent: "center",
                    padding: "16px",
                    gap: "10px",
                  },
                },
                productCustomImage
                  ? el(
                      fragment,
                      null,
                      el("img", {
                        src: productCustomImage,
                        alt: "Preview foto produk",
                        className: "product-photo custom-uploaded-photo",
                        style: { maxHeight: "180px", borderRadius: "12px" },
                      }),
                      el(
                        "div",
                        { style: { display: "flex", gap: "8px" } },
                        el(
                          "label",
                          { className: "btn btn-secondary" },
                          el(Icon, { name: "upload", size: 16 }),
                          " Ganti Foto",
                          el("input", {
                            type: "file",
                            accept: "image/*",
                            hidden: true,
                            onChange: handleImageFileChange,
                          }),
                        ),
                        el(
                          Button,
                          {
                            type: "button",
                            variant: "ghost",
                            className: "danger-text",
                            onClick: () => setProductCustomImage(null),
                          },
                          "Hapus",
                        ),
                      ),
                    )
                  : el(
                      "label",
                      {
                        className: "btn btn-secondary",
                        style: { cursor: "pointer", margin: 0 },
                      },
                      el(Icon, { name: "upload", size: 16 }),
                      " Unggah Foto",
                      el("input", {
                        type: "file",
                        accept: "image/*",
                        hidden: true,
                        onChange: handleImageFileChange,
                      }),
                    ),
              ),
              el(Field, {
                label: "Nama produk",
                placeholder: "Contoh: Kalkulator Ilmiah Casio fx-991ES",
                required: true,
                value: productName,
                onChange: (e) => setProductName(e.target.value),
              }),
              el(
                "div",
                { className: "two-fields" },
                el(Field, {
                  label: "Harga (Rp)",
                  placeholder: "85000",
                  type: "number",
                  min: "1",
                  required: true,
                  value: productPrice,
                  onChange: (e) => setProductPrice(e.target.value),
                }),
                el(Field, {
                  label: "Stok barang",
                  type: "number",
                  min: "0",
                  required: true,
                  value: productStock,
                  onChange: (e) => setProductStock(e.target.value),
                }),
              ),
              el(
                "div",
                { className: "two-fields" },
                el(
                  Select,
                  {
                    label: "Kategori",
                    value: productCategory,
                    onChange: (e) => setProductCategory(e.target.value),
                  },
                  categories
                    .filter((c) => c.name !== "Semua")
                    .map((c) => el("option", { key: c.name }, c.name)),
                ),
                el(
                  Select,
                  {
                    label: "Kondisi barang",
                    value: productCondition,
                    onChange: (e) => setProductCondition(e.target.value),
                  },
                  el("option", { value: "Baru" }, "Baru"),
                  el("option", { value: "Preloved" }, "Preloved"),
                ),
              ),
              el(Textarea, {
                label: "Deskripsi & kelengkapan",
                value: productDescription,
                onChange: (e) => setProductDescription(e.target.value),
                placeholder: "Ceritakan kondisi fisik, kelengkapan, dan alasan jual...",
              }),
              el(
                Notice,
                null,
                el(Icon, { name: "shield" }),
                el("span", null, "Produk akan ditampilkan untuk pembeli di sekitar Bogor Tengah."),
              ),
              error && el(Notice, { error: true }, error),
              el(
                Button,
                { className: "full", type: "submit" },
                editing ? "Simpan Perubahan" : "Terbitkan Produk",
                " ",
                el(Icon, { name: "arrow", size: 17 }),
              ),
            ),
          ),

        screen === "orders" &&
          el(
            fragment,
            null,
            pageHeading(
              orderView === "Penjualan" ? "Pesanan Masuk" : "Pesanan Saya",
              "Transaksi pembelian dan penjualanmu terpisah otomatis.",
            ),
            el(
              "div",
              { className: "segmented" },
              el(
                Button,
                {
                  variant: "ghost",
                  className: orderView === "Pembelian" ? "active" : "",
                  onClick: () => setOrderView("Pembelian"),
                },
                "Pembelian ",
                el("span", { className: "count" }, buyOrders.length),
              ),
              el(
                Button,
                {
                  variant: "ghost",
                  className: orderView === "Penjualan" ? "active" : "",
                  onClick: () => setOrderView("Penjualan"),
                },
                "Penjualan ",
                el("span", { className: "count" }, sellOrders.length),
              ),
            ),
            (() => {
              const displayedOrders = orderView === "Penjualan" ? sellOrders : buyOrders;
              if (!displayedOrders.length) {
                return el(
                  "div",
                  { className: "empty-state" },
                  el(Icon, { name: "orders", size: 40 }),
                  el(
                    "p",
                    null,
                    orderView === "Penjualan"
                      ? "Belum ada pesanan masuk untuk barang jualanmu."
                      : "Kamu belum membuat pesanan pembelian.",
                  ),
                  orderView === "Pembelian" &&
                    el(Button, { onClick: () => go("home") }, "Cari Barang Sekarang"),
                );
              }

              return el(
                "div",
                { className: "order-list" },
                displayedOrders.map((o) => {
                  const realIndex = orders.findIndex((item) => item.id === o.id);
                  const orderPlace = o.place || place;
                  const orderDate = o.date || date;
                  const orderTime = o.time || time;

                  return el(
                    "section",
                    { className: "surface order-card", key: o.id },
                    el(
                      "div",
                      { className: "row-between" },
                      el(
                        "span",
                        { className: "order-id" },
                        el(Icon, { name: "bag", size: 15 }),
                        " ",
                        o.id,
                      ),
                      el(
                        Badge,
                        {
                          tone:
                            o.status === "Selesai"
                              ? "teal"
                              : o.status === "Ditolak"
                                ? "gray"
                                : "orange",
                        },
                        o.status,
                      ),
                    ),
                    el(
                      "div",
                      { className: "mini-product" },
                      el(Photo, { product: o.product }),
                      el(
                        "div",
                        null,
                        el("strong", null, o.product.name),
                        el(
                          "p",
                          { className: "muted" },
                          orderView === "Penjualan"
                            ? `Pembeli: ${o.buyerName}`
                            : `Penjual: ${o.sellerName}`,
                          " \u2022 1 barang",
                        ),
                        el("b", { className: "teal" }, rupiah(o.product.price)),
                      ),
                    ),
                    o.status === "Menunggu Konfirmasi" &&
                      (orderView === "Penjualan"
                        ? el(
                            "div",
                            { className: "two-buttons" },
                            el(
                              Button,
                              {
                                variant: "danger",
                                onClick: () => {
                                  setActiveOrder(realIndex);
                                  setModal("reject");
                                },
                              },
                              "Tolak Pesanan",
                            ),
                            el(
                              Button,
                              {
                                onClick: () => {
                                  setActiveOrder(realIndex);
                                  setOrders((prev) =>
                                    prev.map((x, i) =>
                                      i === realIndex
                                        ? { ...x, status: "Menunggu Titik Temu COD" }
                                        : x,
                                    ),
                                  );
                                  notify("Pesanan diterima! Dana ditahan aman hingga COD selesai.");
                                },
                              },
                              "Terima Pesanan",
                            ),
                          )
                        : el(
                            Notice,
                            null,
                            el(Icon, { name: "clock", size: 18 }),
                            el(
                              "span",
                              null,
                              `Menunggu ${o.sellerName} menerima pesananmu.`,
                            ),
                          )),
                    o.status === "Menunggu Titik Temu COD" &&
                      el(
                        fragment,
                        null,
                        el(
                          Notice,
                          null,
                          el(Icon, { name: "check", size: 18 }),
                          " Pesanan diterima (dana ditahan aman). Yuk, tentukan pertemuan Safe COD!",
                        ),
                        el(
                          Button,
                          {
                            className: "full",
                            onClick: () => {
                              setActiveOrder(realIndex);
                              setPlace(orderPlace);
                              setDate(orderDate);
                              setTime(orderTime);
                              setOutside(false);
                              go("meetup");
                            },
                          },
                          "Atur Titik Temu COD ",
                          el(Icon, { name: "pin", size: 16 }),
                        ),
                      ),
                    o.status === "Jadwal COD Disepakati" &&
                      el(
                        fragment,
                        null,
                        el(
                          "div",
                          { className: "cod-detail" },
                          el(
                            Badge,
                            { tone: "orange" },
                            el(Icon, { name: "calendar", size: 12 }),
                            " JADWAL SAFE COD",
                          ),
                          el("strong", null, orderPlace),
                          el(
                            "p",
                            null,
                            el(Icon, { name: "clock", size: 14 }),
                            " ",
                            new Date(orderDate + "T12:00:00").toLocaleDateString("id-ID", {
                              day: "numeric",
                              month: "long",
                            }),
                            " \u2022 ",
                            orderTime,
                            " WIB",
                          ),
                          el(
                            "span",
                            null,
                            "Temui di area publik. Periksa barang sebelum menyelesaikan.",
                          ),
                        ),
                        orderView === "Penjualan"
                          ? el(
                              Button,
                              {
                                className: "full",
                                onClick: () => {
                                  setActiveOrder(realIndex);
                                  setOrders((prev) =>
                                    prev.map((x, i) =>
                                      i === realIndex
                                        ? { ...x, status: "Menunggu Konfirmasi Pembeli" }
                                        : x,
                                    ),
                                  );
                                  notify(
                                    "Penyerahan dikonfirmasi. Menunggu pembeli menerima barang.",
                                  );
                                },
                              },
                              "Konfirmasi Penyerahan Barang ",
                              el(Icon, { name: "check", size: 16 }),
                            )
                          : el(
                              Button,
                              {
                                className: "full",
                                onClick: () => {
                                  setActiveOrder(realIndex);
                                  settleOrderToSeller(o);
                                  setOrders((prev) =>
                                    prev.map((x, i) =>
                                      i === realIndex
                                        ? { ...x, status: "Selesai", settledToSeller: true }
                                        : x,
                                    ),
                                  );
                                  setSettled(true);
                                  setRating(0);
                                  setReview("");
                                  setReviewed(false);
                                  go("review");
                                  notify("Barang diterima! Dana otomatis masuk ke Dompet Penjual.");
                                },
                              },
                              "Konfirmasi Barang Diterima ",
                              el(Icon, { name: "check", size: 16 }),
                            ),
                      ),
                    o.status === "Menunggu Konfirmasi Pembeli" &&
                      el(
                        fragment,
                        null,
                        el(
                          Notice,
                          null,
                          "Barang sudah diserahkan. ",
                          orderView === "Penjualan"
                            ? "Menunggu konfirmasi penerimaan dari pembeli."
                            : "Pastikan barang sudah kamu terima dengan baik.",
                        ),
                        orderView === "Pembelian" &&
                          el(
                            Button,
                            {
                              className: "full",
                              onClick: () => {
                                setActiveOrder(realIndex);
                                settleOrderToSeller(o);
                                setOrders((prev) =>
                                  prev.map((x, i) =>
                                    i === realIndex
                                      ? { ...x, status: "Selesai", settledToSeller: true }
                                      : x,
                                  ),
                                );
                                setSettled(true);
                                setRating(0);
                                setReview("");
                                setReviewed(false);
                                go("review");
                                notify("Barang diterima! Dana otomatis masuk ke Dompet Penjual.");
                              },
                            },
                            "Sudah Diterima ",
                            el(Icon, { name: "check", size: 16 }),
                          ),
                      ),
                    o.status === "Selesai" &&
                      el(
                        fragment,
                        null,
                        el(
                          Notice,
                          null,
                          el(Icon, { name: "check", size: 18 }),
                          " Transaksi selesai. Dana telah diteruskan ke Dompet LokalShop penjual.",
                        ),
                        el(
                          Button,
                          {
                            variant: "secondary",
                            className: "full",
                            onClick: () => {
                              setActiveOrder(realIndex);
                              go(orderView === "Penjualan" ? "wallet" : "review");
                            },
                          },
                          orderView === "Penjualan"
                            ? "Lihat Dompet LokalShop"
                            : reviewed
                              ? "Lihat Ulasan"
                              : "Beri Penilaian",
                          " ",
                          el(Icon, {
                            name: orderView === "Penjualan" ? "wallet" : "star",
                            size: 16,
                          }),
                        ),
                      ),
                    o.status === "Ditolak" &&
                      el(Notice, null, "Pesanan ditolak. Dana pembeli dikembalikan otomatis."),
                  );
                }),
              );
            })(),
          ),

        screen === "review" &&
          el(
            "div",
            { className: "flow-container" },
            pageHeading("Penilaian & Ulasan"),
            el(
              "div",
              { className: "surface review-panel" },
              el("div", { className: "result-icon" }, el(Icon, { name: "check", size: 35 })),
              el(Title, null, "Barang sudah di tangan!"),
              el("p", { className: "muted" }, "Bagaimana pengalaman belanja lokalmu?"),
              order &&
                el(
                  "div",
                  { className: "mini-product" },
                  el(Photo, { product: order.product }),
                  el(
                    "div",
                    null,
                    el("strong", null, order.product.name),
                    el("p", { className: "muted" }, order.sellerName || order.product.seller),
                  ),
                ),
              el(
                "div",
                { className: "stars", "aria-label": "Penilaian bintang" },
                [1, 2, 3, 4, 5].map((n) =>
                  el(
                    Button,
                    {
                      key: n,
                      variant: "ghost",
                      "aria-label": `${n} bintang`,
                      "aria-pressed": n <= rating,
                      className: n <= rating ? "filled" : "",
                      onClick: () => {
                        if (!reviewed) {
                          setRating(n);
                          setError("");
                        }
                      },
                    },
                    el(Icon, { name: "star", size: 35 }),
                  ),
                ),
              ),
              el(
                "p",
                { className: "muted" },
                rating
                  ? ["", "Kurang baik", "Cukup", "Baik", "Memuaskan", "Luar biasa!"][rating]
                  : "Ketuk bintang untuk memberi nilai",
              ),
              el(Textarea, {
                label: "Ceritakan pengalamanmu (opsional)",
                placeholder: "Barangnya sesuai, penjualnya ramah...",
                value: review,
                readOnly: reviewed,
                onChange: (e) => setReview(e.target.value),
              }),
              error && el(Notice, { error: true }, error),
              reviewed
                ? el(
                    Notice,
                    null,
                    el(Icon, { name: "check" }),
                    " Terima kasih! Ulasanmu berhasil dikirim.",
                  )
                : el(
                    Button,
                    {
                      className: "full",
                      onClick: () => {
                        if (!rating) {
                          setError("Silakan berikan minimal penilaian bintang");
                          return;
                        }
                        setReviewed(true);
                        notify("Ulasan berhasil dikirim. Terima kasih!");
                      },
                    },
                    "Kirim Ulasan",
                  ),
              el(
                Button,
                { variant: "secondary", className: "full", onClick: () => go("orders") },
                "Kembali ke Pesanan ",
                el(Icon, { name: "arrow", size: 17 }),
              ),
            ),
          ),

        screen === "wallet" &&
          el(
            "div",
            { className: "flow-container" },
            pageHeading("Dompet LokalShop", "Semua hasil cerita baikmu, di satu tempat."),
            settled &&
              el(
                Notice,
                null,
                el(Icon, { name: "check" }),
                el("span", null, "Dana penjualan telah diteruskan ke saldo dan siap ditarik kapan saja."),
              ),
            pendingEscrow > 0 &&
              el(
                Notice,
                null,
                el(Icon, { name: "clock" }),
                el(
                  "span",
                  null,
                  `Dana tertahan transaksi COD berjalan: ${rupiah(pendingEscrow)} (otomatis masuk ke saldo setelah pembeli konfirmasi barang diterima).`,
                ),
              ),
            el(
              "section",
              { className: "wallet-card" },
              el("span", null, el(Icon, { name: "wallet", size: 17 }), " SALDO TERSEDIA"),
              el("div", null, rupiah(balance)),
              el("p", null, "Aman tersimpan di Dompet LokalShop sampai kamu melakukan penarikan."),
              el(
                Button,
                {
                  variant: "mint",
                  onClick: () => {
                    setWithdrawAccountName(name || "");
                    setError("");
                    setModal("withdraw");
                  },
                },
                "Tarik Dana ",
                el(Icon, { name: "arrow", size: 16 }),
              ),
              el(Icon, { name: "wallet", size: 120, className: "wallet-watermark" }),
            ),
            el(Title, { small: true }, "Riwayat transaksi"),
            el(
              "section",
              { className: "surface" },
              !transactions.length
                ? el("p", { className: "muted" }, "Belum ada riwayat transaksi dompet.")
                : transactions.map((tx, idx) =>
                    el(
                      "div",
                      { className: "transaction", key: idx },
                      el(
                        "span",
                        { className: "transaction-icon" },
                        el(Icon, { name: tx.type === "credit" ? "wallet" : "arrow" }),
                      ),
                      el(
                        "div",
                        null,
                        el("strong", null, tx.title),
                        el("span", { className: "muted" }, tx.subtitle),
                      ),
                      el("b", { className: tx.type === "credit" ? "teal" : "" }, tx.amount),
                    ),
                  ),
            ),
            el(
              Notice,
              null,
              el(Icon, { name: "shield" }),
              " Dana hasil penjualan otomatis masuk ke saldo setelah transaksi Safe COD selesai.",
            ),
          ),

        screen === "profile" &&
          el(
            "div",
            { className: "flow-container" },
            pageHeading("Profil Saya"),
            el(
              "section",
              { className: "surface profile-card" },
              el("span", { className: "avatar large" }, (name || "U").slice(0, 1).toUpperCase()),
              el(Title, null, loggedIn ? name : "Halo, tetangga!"),
              el(
                "p",
                { className: "muted" },
                loggedIn ? email : "Masuk untuk mulai cerita lokalmu.",
              ),
              loggedIn
                ? el(Badge, null, el(Icon, { name: "shield", size: 12 }), " Akun terverifikasi")
                : el(
                    "div",
                    { className: "two-buttons" },
                    el(Button, { onClick: () => go("login") }, "Masuk"),
                    el(
                      Button,
                      { variant: "secondary", onClick: () => go("register") },
                      "Daftar Akun",
                    ),
                  ),
            ),
            el(
              "section",
              { className: "surface profile-menu" },
              [
                {
                  label: "Dompet LokalShop",
                  icon: "wallet",
                  target: "wallet",
                  value: loggedIn ? rupiah(balance) : "",
                },
                { label: "Pesanan Saya", icon: "orders", target: "orders" },
                { label: "Produk Saya", icon: "box", target: "products" },
                { label: "Produk Favorit", icon: "heart", target: "favorites" },
              ].map((item) =>
                el(
                  Button,
                  {
                    key: item.label,
                    variant: "ghost",
                    onClick: () => go(item.target),
                  },
                  el(Icon, { name: item.icon }),
                  el("span", null, item.label),
                  item.value && el("b", null, item.value),
                  el(Icon, { name: "chevron", size: 16 }),
                ),
              ),
            ),
            loggedIn &&
              el(
                Button,
                {
                  variant: "ghost",
                  className: "full danger-text",
                  onClick: () => {
                    setLoggedIn(false);
                    setUserId(null);
                    setPassword("");
                    go("login");
                    notify("Kamu berhasil keluar");
                  },
                },
                el(Icon, { name: "logout", size: 17 }),
                " Keluar Akun",
              ),
            el(
              "p",
              { className: "fine-print" },
              "LokalShop v1.0 \u2022 Dekat, aman, berkelanjutan.",
            ),
          ),

        (screen === "login" || screen === "register") &&
          el(
            "div",
            { className: "flow-container auth-container" },
            el("div", { className: "auth-mark" }, el(Icon, { name: "bag", size: 35 })),
            el("span", { className: "eyebrow" }, "CERITA BAIK DIMULAI DARI DEKAT"),
            el(Title, null, screen === "login" ? "Senang bertemu lagi." : "Halo, tetangga baru!"),
            el(
              "p",
              { className: "muted" },
              screen === "login"
                ? "Masuk untuk belanja maupun menjual barang di sekitarmu."
                : "Satu akun untuk jual dan belanja lebih dekat.",
            ),
            el(
              "form",
              {
                className: "surface form-stack",
                onSubmit: screen === "login" ? login : register,
                noValidate: true,
              },
              error && el(Notice, { error: true }, error),
              screen === "register" &&
                el(Field, {
                  label: "Nama lengkap",
                  placeholder: "Nama kamu",
                  value: name,
                  onChange: (e) => setName(e.target.value),
                }),
              el(Field, {
                label: "Email",
                placeholder: "nama@email.com",
                value: email,
                onChange: (e) => setEmail(e.target.value),
              }),
              el(
                "div",
                { className: "password-field" },
                el(Field, {
                  label: "Password",
                  type: showPassword ? "text" : "password",
                  placeholder: "Minimal 6 karakter",
                  value: password,
                  onChange: (e) => setPassword(e.target.value),
                }),
                el(
                  Button,
                  {
                    type: "button",
                    variant: "ghost",
                    onClick: () => setShowPassword((s) => !s),
                    "aria-label": "Tampilkan atau sembunyikan password",
                  },
                  el(Icon, { name: "eye", size: 18 }),
                ),
              ),
              screen === "login" &&
                el(
                  Button,
                  {
                    type: "button",
                    variant: "ghost",
                    className: "text-link forgot",
                    onClick: () => {
                      if (!email.includes("@")) {
                        setError("Masukkan alamat email untuk pemulihan password.");
                        return;
                      }
                      setError("");
                      notify(`Tautan pemulihan password telah dikirim ke ${email}`);
                    },
                  },
                  "Lupa Password?",
                ),
              el(
                Button,
                { className: "full", type: "submit", disabled: authLoading },
                authLoading
                  ? "Memproses..."
                  : screen === "login"
                    ? "Masuk"
                    : "Daftar Sekarang",
                " ",
                el(Icon, { name: "arrow", size: 17 }),
              ),
              el(
                "p",
                { className: "auth-switch" },
                screen === "login" ? "Belum punya akun?" : "Sudah punya akun?",
                " ",
                el(
                  Button,
                  {
                    type: "button",
                    variant: "ghost",
                    className: "text-link",
                    onClick: () => go(screen === "login" ? "register" : "login"),
                  },
                  screen === "login" ? "Daftar" : "Masuk",
                ),
              ),
            ),
            el(
              Button,
              { variant: "ghost", className: "full subtle", onClick: () => go("home") },
              "Jelajahi dulu tanpa masuk ",
              el(Icon, { name: "arrow", size: 15 }),
            ),
          ),
      ),

      el(
        "nav",
        { className: "bottom-nav", "aria-label": "Navigasi utama" },
        el(
          "div",
          { className: "bottom-nav-inner" },
          navItems.map((item) =>
            el(
              Button,
              {
                key: item.name,
                variant: "ghost",
                className: `nav-item ${screen === item.target || (item.target === "products" && screen === "add" && editing) ? "active" : ""} ${item.target === "add" ? "nav-sell" : ""}`,
                onClick: () => (item.target === "add" ? editProduct() : go(item.target)),
              },
              el("span", { className: "nav-icon" }, el(Icon, { name: item.icon, size: 22 })),
              el("span", null, item.name),
            ),
          ),
        ),
      ),

      toast &&
        el(
          "div",
          { className: "toast", role: "status" },
          el("span", { className: "toast-check" }, el(Icon, { name: "check", size: 15 })),
          toast,
          el(
            Button,
            { variant: "ghost", onClick: () => setToast(""), "aria-label": "Tutup notifikasi" },
            el(Icon, { name: "close", size: 16 }),
          ),
        ),

      modal &&
        el(
          "div",
          {
            className: "modal-backdrop",
            onClick: (e) => {
              if (e.target === e.currentTarget) setModal("");
            },
          },
          el(
            "section",
            {
              role: "dialog",
              "aria-modal": "true",
              "aria-label": "Dialog LokalShop",
              className: `modal modal-${modal}`,
            },
            el("div", { className: "sheet-handle" }),
            el(
              Button,
              {
                variant: "ghost",
                className: "modal-close",
                onClick: () => setModal(""),
                "aria-label": "Tutup",
              },
              el(Icon, { name: "close" }),
            ),

            modal === "location" &&
              el(
                fragment,
                null,
                el(
                  "div",
                  { className: "radar" },
                  el("div", null),
                  el("div", null),
                  el("div", null),
                  el(Icon, { name: "pin", size: 32 }),
                  scanning && el("span", { className: "radar-sweep" }),
                  el("i", { className: "radar-dot dot-one" }),
                  el("i", { className: "radar-dot dot-two" }),
                ),
                el(Title, null, scanning ? "Mendeteksi lokasi GPS..." : "Harta dekat rumahmu."),
                el(
                  "p",
                  { className: "muted" },
                  "Temukan penjual di sekitar ",
                  locationLabel,
                  el("br", null),
                  "dalam radius ",
                  radius,
                  " km.",
                ),
                el(
                  "div",
                  { className: "location-result" },
                  el(Icon, { name: "pin" }),
                  el(
                    "div",
                    null,
                    el("strong", null, locationLabel),
                    el("span", { className: "muted" }, locationSourceText),
                  ),
                  el(Badge, null, radius, " km"),
                ),
                el(
                  Button,
                  {
                    className: "full",
                    disabled: scanning,
                    onClick: () => detectRealGps(notify, true),
                  },
                  el(Icon, { name: "pin", size: 17 }),
                  scanning ? "Mencocokkan GPS perangkat..." : "Cocokkan Lokasi GPS",
                ),
                el(
                  "p",
                  { className: "fine-print" },
                  "Privasi terjaga. Lokasi persis rumahmu tidak dibagikan.",
                ),
              ),

            modal === "filter" &&
              el(
                fragment,
                null,
                el(Title, null, "Temukan yang paling dekat"),
                el("p", { className: "muted" }, "Atur jangkauan penemuan barangmu."),
                el(
                  Select,
                  {
                    label: "Radius pencarian",
                    value: radius,
                    onChange: (e) => setRadius(e.target.value),
                  },
                  el("option", { value: "1" }, "1 km \u2022 Di sekitar kampus / kos"),
                  el("option", { value: "3" }, "3 km \u2022 Satu lingkungan"),
                  el("option", { value: "5" }, "5 km \u2022 Bogor Tengah"),
                ),
                el(
                  Select,
                  {
                    label: "Kategori barang",
                    value: category,
                    onChange: (e) => setCategory(e.target.value),
                  },
                  categories.map((c) => el("option", { key: c.name }, c.name)),
                ),
                el(
                  Button,
                  {
                    className: "full",
                    onClick: () => {
                      setModal("");
                      notify("Filter pencarian diperbarui");
                    },
                  },
                  "Tampilkan Hasil ",
                  el(Icon, { name: "arrow", size: 17 }),
                ),
              ),

            modal === "stock" &&
              el(
                fragment,
                null,
                el("div", { className: "result-icon orange" }, el(Icon, { name: "box", size: 34 })),
                el(Title, null, "Wah, keduluan tetangga."),
                el(
                  "p",
                  { className: "muted" },
                  "Maaf, stok barang baru saja habis dibeli orang lain",
                ),
                el(Button, { className: "full", onClick: () => go("home") }, "Kembali ke Beranda"),
              ),

            modal === "boost" &&
              el(
                fragment,
                null,
                el("div", { className: "boost-modal-icon" }, el(Icon, { name: "bolt", size: 36 })),
                el(Badge, { tone: "orange" }, "LOKALSHOP SUPER BOOST"),
                el(Title, null, "Lebih terlihat.", el("br", null), "Lebih cepat laku."),
                el(
                  "p",
                  { className: "muted" },
                  "Tempatkan produkmu di barisan depan pencarian sekitar selama 7 hari.",
                ),
                el(
                  "div",
                  { className: "boost-benefits" },
                  el(
                    "span",
                    null,
                    el(Icon, { name: "check", size: 17 }),
                    " Prioritas dalam radius 5 km",
                  ),
                  el(
                    "span",
                    null,
                    el(Icon, { name: "check", size: 17 }),
                    " Badge Super Boost eksklusif",
                  ),
                  el(
                    "span",
                    null,
                    el(Icon, { name: "check", size: 17 }),
                    " Jangkau lebih banyak pembeli lokal",
                  ),
                ),
                el(
                  "div",
                  { className: "summary-line" },
                  el("span", null, "Sekali boost, 7 hari"),
                  el("strong", { className: "detail-price" }, rupiah(SUPER_BOOST_FEE)),
                ),
                el(
                  "div",
                  { className: "form-stack", style: { marginTop: "8px", marginBottom: "12px" } },
                  ["E-wallet / QRIS", "Dompet LokalShop"].map((m, i) =>
                    el(
                      Button,
                      {
                        key: m,
                        variant: "ghost",
                        className: `payment-option ${method === m ? "selected" : ""}`,
                        onClick: () => setMethod(m),
                      },
                      el(
                        "span",
                        { className: "method-icon" },
                        el(Icon, { name: i === 0 ? "grid" : "wallet" }),
                      ),
                      el(
                        "span",
                        null,
                        el("strong", null, m),
                        el(
                          "small",
                          null,
                          i === 0
                            ? "Scan QRIS GoPay, OVO, DANA, ShopeePay, atau Mobile Banking"
                            : `Saldo tersedia ${rupiah(balance)}`,
                        ),
                      ),
                      el("i", { className: "radio" }),
                    ),
                  ),
                ),
                el(
                  Button,
                  {
                    className: "full",
                    onClick: () => {
                      if (!requireAuth("mengaktifkan Super Boost")) return;
                      if (method === "Dompet LokalShop" && balance < SUPER_BOOST_FEE) {
                        notify("Saldo Dompet LokalShop tidak cukup. Pilih E-wallet / QRIS.");
                        return;
                      }
                      setPaymentType("boost");
                      setLocked(true);
                      setSeconds(899);
                      setModal("");
                      go("payment");
                    },
                  },
                  el(Icon, { name: "bolt", size: 17 }),
                  " Lanjut Bayar ",
                  rupiah(SUPER_BOOST_FEE),
                ),
                el(
                  "p",
                  { className: "fine-print" },
                  "Pilih QRIS jika saldo Dompet LokalShop belum mencukupi.",
                ),
              ),

            modal === "delete" &&
              el(
                fragment,
                null,
                el(
                  "div",
                  { className: "result-icon orange" },
                  el(Icon, { name: "trash", size: 32 }),
                ),
                el(Title, null, "Hapus produk ini?"),
                el(
                  "p",
                  { className: "muted" },
                  activeSelected.name,
                  " akan dihapus dari daftar produkmu.",
                ),
                el(
                  Button,
                  {
                    variant: "danger",
                    className: "full",
                    onClick: () => {
                      setProducts((ps) =>
                        ps.filter(
                          (p) =>
                            !(
                              p.id === activeSelected.id &&
                              p.sellerEmail?.toLowerCase() === currentEmail
                            ),
                        ),
                      );
                      setModal("");
                      notify("Produk berhasil dihapus");
                    },
                  },
                  "Ya, Hapus Produk",
                ),
                el(
                  Button,
                  { variant: "secondary", className: "full", onClick: () => setModal("") },
                  "Batal",
                ),
              ),

            modal === "reject" &&
              el(
                fragment,
                null,
                el(Title, null, "Tolak pesanan?"),
                el("p", { className: "muted" }, "Beri tahu pembeli alasan penolakannya."),
                ["Stok fisik rusak", "Tidak bisa menjangkau titik COD"].map((r) =>
                  el(
                    Button,
                    {
                      key: r,
                      variant: "secondary",
                      className: `reason-option ${reason === r ? "selected" : ""}`,
                      onClick: () => setReason(r),
                    },
                    el("i", { className: "radio" }),
                    r,
                  ),
                ),
                el(
                  Notice,
                  null,
                  el(Icon, { name: "shield" }),
                  el(
                    "span",
                    null,
                    "Dana pembeli akan dikembalikan otomatis ke metode pembayaran semula.",
                  ),
                ),
                el(
                  Button,
                  {
                    variant: "danger",
                    className: "full",
                    onClick: () => {
                      updateStatus("Ditolak");
                      setProducts((ps) =>
                        ps.map((p) =>
                          p.id === order.product.id ? { ...p, stock: Math.max(p.stock, 1) } : p,
                        ),
                      );
                      setModal("");
                      notify(`Pesanan ditolak: ${reason}. Refund diproses otomatis.`);
                    },
                  },
                  "Konfirmasi Tolak Pesanan",
                ),
                el(
                  Button,
                  { variant: "ghost", className: "full", onClick: () => setModal("") },
                  "Kembali",
                ),
              ),

            modal === "notifications" &&
              el(
                fragment,
                null,
                el(Title, null, "Notifikasi"),
                el(
                  "div",
                  { className: "notification-entry" },
                  el("span", { className: "transaction-icon" }, el(Icon, { name: "pin" })),
                  el(
                    "div",
                    null,
                    el("strong", null, "Selamat datang di LokalShop!"),
                    el(
                      "p",
                      { className: "muted" },
                      "Temukan barang baru & preloved terdekat di sekitar Bogor Tengah.",
                    ),
                    el("small", null, "Baru saja"),
                  ),
                ),
                settled &&
                  el(
                    Notice,
                    null,
                    el(Icon, { name: "wallet" }),
                    " Dana penjualan telah diteruskan ke saldo Dompet LokalShop",
                  ),
                el(
                  Button,
                  { className: "full", onClick: () => go("orders") },
                  "Lihat Pesanan ",
                  el(Icon, { name: "arrow", size: 16 }),
                ),
              ),

            modal === "withdraw" &&
              el(
                fragment,
                null,
                el(Title, null, "Tarik Dana"),
                el("p", { className: "muted" }, "Saldo tersedia: ", rupiah(balance)),
                el(
                  "form",
                  { className: "form-stack", onSubmit: handleWithdrawSubmit },
                  el(
                    Select,
                    {
                      label: "Bank / E-Wallet Tujuan",
                      value: withdrawMethod,
                      onChange: (e) => setWithdrawMethod(e.target.value),
                    },
                    ["Bank Jago", "BCA", "BRI", "BNI", "Mandiri", "GoPay", "DANA", "OVO", "ShopeePay"].map(
                      (bank) => el("option", { key: bank, value: bank }, bank),
                    ),
                  ),
                  el(Field, {
                    label: "Nomor Rekening / Nomor HP",
                    placeholder: "Contoh: 109876543210",
                    required: true,
                    value: withdrawAccount,
                    onChange: (e) => setWithdrawAccount(e.target.value),
                  }),
                  el(Field, {
                    label: "Nama Pemilik Rekening",
                    placeholder: "Nama sesuai rekening",
                    required: true,
                    value: withdrawAccountName,
                    onChange: (e) => setWithdrawAccountName(e.target.value),
                  }),
                  el(Field, {
                    label: "Nominal Penarikan (Rp)",
                    type: "number",
                    min: "10000",
                    max: String(balance),
                    placeholder: "Minimal Rp 10.000",
                    required: true,
                    value: withdrawAmount,
                    onChange: (e) => setWithdrawAmount(e.target.value),
                  }),
                  error && el(Notice, { error: true }, error),
                  el(
                    Button,
                    { type: "submit", className: "full" },
                    "Kirim Penarikan ",
                    el(Icon, { name: "arrow", size: 16 }),
                  ),
                ),
              ),
          ),
        ),
    );
  }

  const paymentInterval = setInterval(() => {
    if (screen !== "payment" || !locked) return;
    setSeconds(Math.max(0, seconds - 1));
    if (seconds === 0) expireCurrentPayment();
  }, 1000);

  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape" && modal) setModal("");
    if (event.key !== "Tab" || !modal) return;
    const items = Array.from(
      document.querySelectorAll(
        '[role="dialog"] button:not(:disabled),[role="dialog"] input,[role="dialog"] select,[role="dialog"] textarea',
      ),
    );
    if (!items.length) return;
    const first = items[0],
      last = items[items.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    }
    if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  });

  window.addEventListener(
    "pagehide",
    () => {
      clearInterval(paymentInterval);
      clearTimeout(scanTimer);
      clearTimeout(toastTimer);
    },
    { once: true },
  );

  detectRealGps(null, false);
  syncBarangFromServer();
  render();
})();