package com.example.lokalshop.controller; // Mendeklarasikan package tempat class controller ini berada untuk pengelompokan modul (Modularitas PBO)

import com.example.lokalshop.model.*; // Mengimpor seluruh class entitas/model (Barang, Pengguna, Transaksi, dll.) agar bisa diinstansiasi dan dimanipulasi di sini
import com.example.lokalshop.repository.*; // Mengimpor seluruh interface repository untuk akses abstrak ke database PostgreSQL
import jakarta.servlet.http.HttpSession; // Mengimpor HttpSession untuk menyimpan objek state pengguna yang sedang login selama sesi berlangsung
import org.springframework.http.HttpStatus; // Mengimpor kode status HTTP (200 OK, 400 Bad Request, 401 Unauthorized, dll.)
import org.springframework.http.ResponseEntity; // Mengimpor ResponseEntity sebagai pembungkus respons HTTP beserta payload JSON-nya
import org.springframework.stereotype.Controller; // Mengimpor anotasi @Controller dari Spring MVC
import org.springframework.ui.Model; // Mengimpor objek Model untuk mengirim data atribut dari Controller ke halaman View
import org.springframework.web.bind.annotation.*; // Mengimpor anotasi pemetaan request HTTP (@GetMapping, @PostMapping, @PutMapping, @DeleteMapping, @RequestBody, dll.)
import org.springframework.web.multipart.MultipartFile; // Mengimpor MultipartFile untuk menangani objek unggahan file gambar barang dari form
import org.springframework.web.servlet.mvc.support.RedirectAttributes; // Mengimpor RedirectAttributes untuk mengirim pesan notifikasi sementara (flash message) saat redirect halaman

import java.math.BigDecimal; // Mengimpor BigDecimal agar perhitungan nominal harga dan saldo presisi tanpa galat pembulatan desimal
import java.time.LocalDateTime; // Mengimpor LocalDateTime untuk mencatat stempel waktu transaksi, jadwal COD, dan durasi boost
import java.util.*; // Mengimpor struktur data Collection Java (List, Map, HashMap, Set, Optional, UUID, Base64)
import java.util.stream.Collectors; // Mengimpor Collectors untuk mengumpulkan hasil pemrosesan Java Stream menjadi List atau Set


@Controller // [ARSITEKTUR MVC] Menandai class ini sebagai Controller yang mengatur alur request user antara View (UI) dan Model/Database
public class LokalShopController {

    // [ENCAPSULATION & ABSTRACTION] Seluruh dependensi repository dideklarasikan 'private final' agar tidak bisa diubah atau diakses langsung dari luar class
    // [INHERITANCE] Setiap interface repository ini mewarisi method CRUD abstrak bawaan dari induk JpaRepository
    private final BarangRepository barangRepo;
    private final CodPointRepository codPointRepo;
    private final PenggunaRepository penggunaRepo;
    private final TransaksiRepository transaksiRepo;
    private final SuperBoostRepository boostRepo;
    private final PembayaranRepository pembayaranRepo;
    private final UlasanRepository ulasanRepo;

    // [CONSTRUCTOR & DEPENDENCY INJECTION] Konstruktor berparameter yang otomatis dipanggil Spring untuk menyuntikkan objek implementasi repository saat aplikasi dijalankan
    public LokalShopController(
            BarangRepository barangRepo,
            CodPointRepository codPointRepo,
            PenggunaRepository penggunaRepo,
            TransaksiRepository transaksiRepo,
            SuperBoostRepository boostRepo,
            PembayaranRepository pembayaranRepo,
            UlasanRepository ulasanRepo) {
        // Menginisialisasi atribut instance (this) dengan objek repository yang disuntikkan
        this.barangRepo = barangRepo;
        this.codPointRepo = codPointRepo;
        this.penggunaRepo = penggunaRepo;
        this.transaksiRepo = transaksiRepo;
        this.boostRepo = boostRepo;
        this.pembayaranRepo = pembayaranRepo;
        this.ulasanRepo = ulasanRepo;
    }

    // ==========================================
    // HALAMAN UTAMA (UI SPA DARI STATIC/INDEX.HTML)
    // ==========================================

    @GetMapping("/") // [ROUTING HTTP GET] Memetakan alamat URL utama ("/") ke method halamanUtama()
    public String halamanUtama() {
        // Meneruskan request langsung ke file statis index.html (Single Page Application)
        return "forward:/index.html";
    }

    // ==========================================
    // BAGIAN AUTENTIKASI (LOGIN, REGISTER, LOGOUT)
    // ==========================================

    @GetMapping("/login") // Memetakan URL "/login" untuk menampilkan halaman masuk
    public String halamanLogin(HttpSession session) {
        // Mengecek apakah di dalam objek session sudah tersimpan atribut "userLogin"
        if (session.getAttribute("userLogin") != null) {
            // Jika sudah login, langsung arahkan ke beranda
            return "redirect:/";
        }
        // Jika belum login, tampilkan view login
        return "login";
    }

    @PostMapping("/login") // [ROUTING HTTP POST] Memproses data form login yang dikirim user
    public String prosesLogin(
            @RequestParam String email, // Mengambil parameter input 'email' dari request HTTP
            @RequestParam String password, // Mengambil parameter input 'password' dari request HTTP
            HttpSession session, // Menyuntikkan objek sesi HTTP pengguna
            RedirectAttributes redirectAttrs) { // Menyuntikkan objek pembawa pesan error saat redirect

        // [ABSTRACTION & NULL-SAFETY] Memanggil method abstrak findByEmail() yang mengembalikan pembungkus Optional<Pengguna>
        Optional<Pengguna> userOpt = penggunaRepo.findByEmail(email);
        // Mengecek apakah objek Pengguna ditemukan di DB dan password-nya cocok dengan input
        if (userOpt.isPresent() && userOpt.get().getPassword().equals(password)) {
            // Menyimpan objek Pengguna ke dalam HttpSession sebagai tanda user aktif login
            session.setAttribute("userLogin", userOpt.get());
            // Mengarahkan kembali ke halaman beranda
            return "redirect:/";
        }
        // Menambahkan atribut flash error jika email tidak ditemukan atau password salah
        redirectAttrs.addFlashAttribute("error", "Email atau password salah!");
        // Mengembalikan user ke halaman login
        return "redirect:/login";
    }

    @PostMapping("/register") // Memetakan pengiriman form pendaftaran akun baru
    public String prosesRegister(
            @RequestParam String nama,
            @RequestParam String email,
            @RequestParam String nomorTelepon,
            @RequestParam String password,
            @RequestParam String koordinatLokasi,
            HttpSession session,
            RedirectAttributes redirectAttrs) {

        // Validasi keunikan email sebelum membuat objek Pengguna baru
        if (penggunaRepo.findByEmail(email).isPresent()) {
            redirectAttrs.addFlashAttribute("error", "Email sudah terdaftar, silakan langsung masuk.");
            return "redirect:/login";
        }

        // [INSTANSIASI OBJEK] Membuat instans objek baru dari class Pengguna menggunakan keyword 'new'
        Pengguna baru = new Pengguna();
        // [ENCAPSULATION - SETTER] Mengisi atribut-atribut private milik objek 'baru' melalui method setter publik
        baru.setNama(nama);
        baru.setEmail(email);
        baru.setNomorTelepon(nomorTelepon);
        baru.setPassword(password);
        baru.setKoordinatLokasi(koordinatLokasi);
        baru.setSaldo(BigDecimal.ZERO); // Mengatur saldo awal objek Pengguna baru menjadi 0
        // [PERSISTENCE / ABSTRACTION] Menyimpan objek Java 'baru' ke tabel 'pengguna' di PostgreSQL lewat method save()
        Pengguna saved = penggunaRepo.save(baru);

        // Menyimpan objek Pengguna yang baru terdaftar ke sesi aktif
        session.setAttribute("userLogin", saved);
        return "redirect:/";
    }

    @GetMapping("/logout") // Memetakan URL keluar akun
    public String prosesLogout(HttpSession session) {
        // Menghapus seluruh objek data sesi yang tersimpan di server
        session.invalidate();
        return "redirect:/login";
    }

    // ==========================================
    // BAGIAN KATALOG & LISTING BARANG
    // ==========================================

    @GetMapping("/barang/tambah") // Menampilkan form tambah barang jualan
    public String formTambahBarang(HttpSession session, Model model) {
        // [TYPE CASTING] Mengambil atribut session bertipe Object lalu di-cast secara eksplisit menjadi class Pengguna
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        // Proteksi akses: jika belum login, lempar ke halaman login
        if (userAktif == null) return "redirect:/login";
        // Mengirim objek userAktif ke lapisan View melalui objek Model
        model.addAttribute("userAktif", userAktif);
        return "tambah-barang";
    }

    @PostMapping("/barang/simpan") // Memproses penyimpanan barang baru yang diunggah penjual
    public String simpanBarang(
            @RequestParam String namaBarang,
            @RequestParam String kategori,
            @RequestParam BigDecimal harga,
            @RequestParam String kondisiBarang,
            @RequestParam String deskripsi,
            @RequestParam MultipartFile fotoFile,
            @RequestParam(required = false) Boolean aktifkanBoost,
            HttpSession session,
            RedirectAttributes redirectAttrs) {

        // Mengambil objek penjual yang sedang aktif dari sesi
        Pengguna penjual = (Pengguna) session.getAttribute("userLogin");
        if (penjual == null) return "redirect:/login";

        // Validasi keberadaan file foto barang
        if (fotoFile == null || fotoFile.isEmpty()) {
            redirectAttrs.addFlashAttribute("error", "Foto barang wajib diunggah!");
            return "redirect:/barang/tambah";
        }

        // [INSTANSIASI & COMPOSITION] Membuat objek Barang baru dan menghubungkannya dengan objek Pengguna (penjual)
        Barang barang = new Barang();
        barang.setPenjual(penjual); // Menyuntikkan referensi objek Pengguna ke atribut 'penjual' milik Barang
        barang.setNamaBarang(namaBarang);
        barang.setHarga(harga);
        barang.setKondisiBarang(kondisiBarang);
        barang.setDeskripsi("[" + kategori + "] " + deskripsi);

        try { // [EXCEPTION HANDLING] Blok try-catch untuk menangani potensi error pembacaan stream byte file gambar
            // Mengecek tipe MIME file gambar, default ke image/jpeg jika null
            String contentType = fotoFile.getContentType() != null ? fotoFile.getContentType() : "image/jpeg";
            // Mengonversi array byte gambar menjadi string teks Base64 agar bisa disimpan di kolom teks database
            String base64Image = Base64.getEncoder().encodeToString(fotoFile.getBytes());
            // Menyimpan format Data URI gambar ke atribut fotoBarang
            barang.setFotoBarang("data:" + contentType + ";base64," + base64Image);
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("error", "Gagal memproses file foto. Coba gunakan gambar lain.");
            return "redirect:/barang/tambah";
        }

        // Mengecek apakah penjual mencentang fitur promosi Super Boost
        if (aktifkanBoost != null && aktifkanBoost) {
            // Mengatur status barang menunggu pembayaran boost
            barang.setStatusListing("Menunggu Pembayaran");
            // Menyimpan objek Barang terlebih dahulu agar mendapatkan Primary Key (idBarang) dari DB
            Barang savedBarang = barangRepo.save(barang);

            // [INSTANSIASI & RELASI OBJEK] Membuat objek SuperBoost dan mengaitkannya ke objek savedBarang
            SuperBoost boost = new SuperBoost();
            boost.setBarang(savedBarang);
            boost.setDurasiJam(24);
            boost.setHargaBoost(new BigDecimal("5000.00"));
            boost.setWaktuMulai(LocalDateTime.now());
            boost.setWaktuSelesai(LocalDateTime.now().plusHours(24));
            boost.setStatusBoost("Pending");
            SuperBoost savedBoost = boostRepo.save(boost);

            // Mengarahkan penjual ke halaman pembayaran boost berdasarkan ID objek boost yang baru dibuat
            return "redirect:/boost/pembayaran/" + savedBoost.getIdBoost();
        } else {
            // Jika tanpa boost, barang langsung berstatus Tersedia di katalog
            barang.setStatusListing("Tersedia");
            barangRepo.save(barang);
            return "redirect:/";
        }
    }

    // ==========================================
    // BAGIAN EDIT & HAPUS BARANG (CRUD)
    // ==========================================

    @GetMapping("/barang/edit/{idBarang}") // @PathVariable menangkap nilai {idBarang} langsung dari segmen URL
    public String formEditBarang(@PathVariable Integer idBarang, HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        // Mencari objek Barang berdasar ID; melempar NoSuchElementException jika tidak ditemukan
        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        // [OBJECT GRAPH NAVIGATION & OTORISASI] Mengakses ID pemilik lewat barang -> getPenjual() -> getIdPengguna() untuk memastikan hanya pemilik sah yang bisa mengedit
        if (!barang.getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()) ||
            "Terjual".equalsIgnoreCase(barang.getStatusListing())) {
            return "redirect:/penjual";
        }

        // Memisahkan prefix kategori "[Kategori] " dari string deskripsi
        String kategoriTerpilih = "Lainnya";
        String deskripsiBersih = barang.getDeskripsi() != null ? barang.getDeskripsi() : "";
        if (deskripsiBersih.startsWith("[") && deskripsiBersih.contains("] ")) {
            int endIdx = deskripsiBersih.indexOf("] ");
            kategoriTerpilih = deskripsiBersih.substring(1, endIdx);
            deskripsiBersih = deskripsiBersih.substring(endIdx + 2);
        }

        model.addAttribute("userAktif", userAktif);
        model.addAttribute("barang", barang);
        model.addAttribute("kategoriTerpilih", kategoriTerpilih);
        model.addAttribute("deskripsiBersih", deskripsiBersih);
        return "edit-barang";
    }

    @PostMapping("/barang/update/{idBarang}") // Memproses pembaruan state objek Barang yang sudah ada
    public String updateBarang(
            @PathVariable Integer idBarang,
            @RequestParam String namaBarang,
            @RequestParam String kategori,
            @RequestParam BigDecimal harga,
            @RequestParam String kondisiBarang,
            @RequestParam String deskripsi,
            @RequestParam(required = false) MultipartFile fotoFile,
            HttpSession session,
            RedirectAttributes redirectAttrs) {

        Pengguna penjual = (Pengguna) session.getAttribute("userLogin");
        if (penjual == null) return "redirect:/login";

        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        // Validasi kepemilikan objek barang
        if (!barang.getPenjual().getIdPengguna().equals(penjual.getIdPengguna())) {
            return "redirect:/penjual";
        }

        // Memodifikasi state atribut objek Barang menggunakan method setter
        barang.setNamaBarang(namaBarang);
        barang.setHarga(harga);
        barang.setKondisiBarang(kondisiBarang);
        barang.setDeskripsi("[" + kategori + "] " + deskripsi);

        // Jika penjual mengunggah foto pengganti, perbarui atribut fotoBarang
        if (fotoFile != null && !fotoFile.isEmpty()) {
            try {
                String contentType = fotoFile.getContentType() != null ? fotoFile.getContentType() : "image/jpeg";
                String base64Image = Base64.getEncoder().encodeToString(fotoFile.getBytes());
                barang.setFotoBarang("data:" + contentType + ";base64," + base64Image);
            } catch (Exception e) {
                redirectAttrs.addFlashAttribute("error", "Gagal memperbarui file foto.");
                return "redirect:/barang/edit/" + idBarang;
            }
        }

        // Menyimpan perubahan state objek ke database (SQL UPDATE otomatis oleh JPA)
        barangRepo.save(barang);
        redirectAttrs.addFlashAttribute("sukses", "Data barang berhasil diperbarui!");
        return "redirect:/penjual";
    }

    @PostMapping("/barang/hapus/{idBarang}") // Menghapus entitas Barang dari database
    public String hapusBarang(@PathVariable Integer idBarang, HttpSession session, RedirectAttributes redirectAttrs) {
        Pengguna penjual = (Pengguna) session.getAttribute("userLogin");
        if (penjual == null) return "redirect:/login";

        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        if (!barang.getPenjual().getIdPengguna().equals(penjual.getIdPengguna())) {
            return "redirect:/penjual";
        }

        // [JAVA STREAM & LAMBDA EXPRESSION] Mengecek integritas referensial: apakah objek Barang ini sudah pernah masuk ke objek Transaksi manapun
        boolean adaTransaksi = transaksiRepo.findAll().stream()
                .anyMatch(t -> t.getBarang().getIdBarang().equals(idBarang));
        if (adaTransaksi) {
            redirectAttrs.addFlashAttribute("error", "Barang tidak dapat dihapus karena sudah memiliki riwayat transaksi COD.");
            return "redirect:/penjual";
        }

        // Menyaring seluruh objek SuperBoost yang berelasi dengan barang ini agar dihapus terlebih dahulu (mencegah Foreign Key constraint error)
        List<SuperBoost> boosts = boostRepo.findAll().stream()
                .filter(b -> b.getBarang().getIdBarang().equals(idBarang))
                .collect(Collectors.toList());
        if (!boosts.isEmpty()) {
            boostRepo.deleteAll(boosts);
        }

        // Menghapus objek Barang dari database (SQL DELETE)
        barangRepo.delete(barang);
        redirectAttrs.addFlashAttribute("sukses", "Barang berhasil dihapus dari lapak!");
        return "redirect:/penjual";
    }

    @GetMapping("/boost/pembayaran/{idBoost}") // Menampilkan halaman pembayaran fitur Super Boost
    public String halamanPembayaranBoost(@PathVariable Integer idBoost, HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";
        SuperBoost boost = boostRepo.findById(idBoost).orElseThrow();
        model.addAttribute("userAktif", userAktif);
        model.addAttribute("boost", boost);
        return "pembayaran-boost";
    }

    @PostMapping("/boost/bayar/{idBoost}") // Mengaktifkan status Super Boost setelah pembayaran dikonfirmasi
    public String prosesBayarBoost(@PathVariable Integer idBoost) {
        SuperBoost boost = boostRepo.findById(idBoost).orElseThrow();
        // Memperbarui state objek SuperBoost menjadi Aktif selama 24 jam ke depan
        boost.setStatusBoost("Aktif");
        boost.setWaktuMulai(LocalDateTime.now());
        boost.setWaktuSelesai(LocalDateTime.now().plusHours(24));
        boostRepo.save(boost);

        // Mengambil referensi objek Barang induk dari objek SuperBoost lalu mengubah statusnya menjadi Tersedia
        Barang barang = boost.getBarang();
        barang.setStatusListing("Tersedia");
        barangRepo.save(barang);

        return "redirect:/";
    }

    // ==========================================
    // BAGIAN TRANSAKSI PEMBELI & PENJUAL (QRIS)
    // ==========================================

    @GetMapping("/transaksi/ajukan/{idBarang}") // Menampilkan form pengajuan COD dan menentukan titik temu terdekat
    public String formPengajuan(
            @PathVariable Integer idBarang,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lon,
            HttpSession session,
            Model model) {

        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Barang barang = barangRepo.findById(idBarang).orElseThrow();

        // Mencegah penjual membeli barangnya sendiri atau membeli barang yang sudah tidak tersedia
        if (barang.getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()) ||
            !"Tersedia".equalsIgnoreCase(barang.getStatusListing())) {
            return "redirect:/";
        }

        // Mengambil seluruh koleksi objek CodPoint dari tabel cod_point
        List<CodPoint> semuaTitik = codPointRepo.findAll();

        // Menentukan koordinat aktif: memakai GPS browser jika dikirim, atau fallback ke koordinat profil user
        String koordinatAktif = (lat != null && lon != null) 
                ? lat + ", " + lon 
                : userAktif.getKoordinatLokasi();

        // Memanggil method helper internal untuk mencari objek CodPoint dengan jarak terdekat
        CodPoint codPointTerpilih = cariCodPointTerdekat(koordinatAktif, semuaTitik);

        model.addAttribute("userAktif", userAktif);
        model.addAttribute("barang", barang);
        model.addAttribute("codPointTerpilih", codPointTerpilih);
        model.addAttribute("koordinatPembeli", koordinatAktif);
        return "form-pengajuan";
    }

    // [ENCAPSULATION - PRIVATE HELPER METHOD] Logika perhitungan jarak spasial (Rumus Haversine) disembunyikan sebagai method private agar hanya dipanggil di dalam controller ini
    private CodPoint cariCodPointTerdekat(String koordUser, List<CodPoint> daftarTitik) {
        if (daftarTitik.isEmpty()) return new CodPoint();
        try {
            // Memecah string "latitude, longitude" milik user menjadi dua angka desimal (double)
            String[] partsUser = koordUser.split(",");
            double lat1 = Double.parseDouble(partsUser[0].trim());
            double lon1 = Double.parseDouble(partsUser[1].trim());

            CodPoint terdekat = daftarTitik.get(0);
            double jarakTerpendek = Double.MAX_VALUE;

            // Iterasi (for-each) terhadap setiap objek CodPoint dalam List
            for (CodPoint titik : daftarTitik) {
                String[] partsTitik = titik.getKoordinatLokasi().split(",");
                double lat2 = Double.parseDouble(partsTitik[0].trim());
                double lon2 = Double.parseDouble(partsTitik[1].trim());

                // Menghitung selisih sudut lintang dan bujur dalam radian
                double dLat = Math.toRadians(lat2 - lat1);
                double dLon = Math.toRadians(lon2 - lon1);
                // Formula Haversine untuk menghitung jarak lengkung permukaan bumi (radius 6371 km)
                double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                           Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                           Math.sin(dLon / 2) * Math.sin(dLon / 2);
                double jarak = 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

                // Menyimpan referensi objek CodPoint apabila jaraknya lebih dekat dari kandidat sebelumnya
                if (jarak < jarakTerpendek) {
                    jarakTerpendek = jarak;
                    terdekat = titik;
                }
            }
            return terdekat;
        } catch (Exception e) {
            // Fallback aman ke titik COD pertama jika format koordinat tidak valid
            return daftarTitik.get(0);
        }
    }

    @PostMapping("/transaksi/simpan") // Menyimpan pengajuan transaksi COD beserta record pembayaran escrow
    public String simpanTransaksi(
            @RequestParam Integer idBarang,
            @RequestParam Integer idCod,
            @RequestParam(defaultValue = "1") Integer jumlahBarang,
            @RequestParam String waktuPertemuan,
            HttpSession session) {

        Pengguna pembeli = (Pengguna) session.getAttribute("userLogin");
        if (pembeli == null) return "redirect:/login";

        Barang barang = barangRepo.findById(idBarang).orElseThrow();

        if (barang.getPenjual().getIdPengguna().equals(pembeli.getIdPengguna()) ||
            !"Tersedia".equalsIgnoreCase(barang.getStatusListing())) {
            return "redirect:/";
        }

        CodPoint codPoint = codPointRepo.findById(idCod).orElseThrow();
        BigDecimal biayaLayanan = new BigDecimal("2000.00");
        BigDecimal totalBayar = barang.getHarga().add(biayaLayanan);

        // [COMPOSITION / ASOSIASI OBJEK] Merangkai 3 objek terpisah (Barang, Pengguna pembeli, CodPoint) ke dalam 1 objek Transaksi baru
        Transaksi trx = new Transaksi();
        trx.setBarang(barang);
        trx.setPembeli(pembeli);
        trx.setCodPoint(codPoint);
        trx.setKodePengajuan("TRX-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase()); // Membuat kode unik acak 6 karakter
        trx.setJumlahBarang(1);
        trx.setBiayaLayanan(biayaLayanan);
        trx.setTotalHarga(totalBayar);
        trx.setStatusTransaksi("Pengajuan");
        trx.setWaktuPertemuan(LocalDateTime.parse(waktuPertemuan));
        Transaksi savedTrx = transaksiRepo.save(trx);

        // [RELASI 1-KE-1] Menginstansiasi objek Pembayaran yang terikat eksklusif pada objek savedTrx
        Pembayaran bayar = new Pembayaran();
        bayar.setTransaksi(savedTrx);
        bayar.setMetodePembayaran("QRIS");
        bayar.setNominal(totalBayar);
        bayar.setStatusPembayaran("Pending");
        bayar.setStatusDana("Ditahan"); // Status awal dana escrow sebelum pertemuan COD selesai
        pembayaranRepo.save(bayar);

        return "redirect:/transaksi";
    }

    @GetMapping("/transaksi") // Menampilkan daftar riwayat pengajuan COD milik pembeli yang sedang login
    public String halamanRiwayatCod(HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        // Menyaring objek Transaksi yang pembeli-nya adalah userAktif
        List<Transaksi> transaksiPembeli = transaksiRepo.findAll().stream()
                .filter(t -> t.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna()))
                .collect(Collectors.toList());

        // [POLYMORPHISM - INTERFACE MAP] Menggunakan Map<Integer, String> dengan implementasi HashMap untuk memetakan ID transaksi ke status bayarnya
        Map<Integer, String> statusBayarMap = new HashMap<>();
        for (Transaksi t : transaksiPembeli) {
            pembayaranRepo.findByTransaksi(t).ifPresent(b ->
                statusBayarMap.put(t.getIdTransaksi(), b.getStatusPembayaran())
            );
        }

        // Memetakan ID transaksi ke objek Ulasan jika pembeli sudah memberikan ulasan
        Map<Integer, Ulasan> ulasanMap = new HashMap<>();
        for (Transaksi t : transaksiPembeli) {
            ulasanRepo.findByTransaksi(t).ifPresent(u -> ulasanMap.put(t.getIdTransaksi(), u));
        }

        model.addAttribute("userAktif", userAktif);
        model.addAttribute("daftarTransaksi", transaksiPembeli);
        model.addAttribute("statusBayarMap", statusBayarMap);
        model.addAttribute("ulasanMap", ulasanMap);
        return "riwayat-cod";
    }

    @GetMapping("/transaksi/bayar/{idTransaksi}") // Menampilkan halaman instruksi pembayaran QRIS
    public String halamanBayarQris(@PathVariable Integer idTransaksi, HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (!trx.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna())) {
            return "redirect:/transaksi";
        }

        model.addAttribute("userAktif", userAktif);
        model.addAttribute("trx", trx);
        return "pembayaran-cod";
    }

    @PostMapping("/transaksi/bayar/{idTransaksi}") // Mengonfirmasi pelunasan QRIS dan menahan dana di sistem escrow
    public String prosesBayarQris(@PathVariable Integer idTransaksi, HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna())) {
            // Mengubah state objek Pembayaran menjadi Berhasil dengan status dana tetap Ditahan
            pembayaranRepo.findByTransaksi(trx).ifPresent(bayar -> {
                bayar.setStatusPembayaran("Berhasil");
                bayar.setStatusDana("Ditahan");
                bayar.setWaktuBayar(LocalDateTime.now());
                pembayaranRepo.save(bayar);
            });

            // Mengunci status objek Barang menjadi Terjual agar tidak dibeli orang lain
            Barang barang = trx.getBarang();
            barang.setStatusListing("Terjual");
            barangRepo.save(barang);
        }
        return "redirect:/transaksi";
    }

    @GetMapping("/penjual") // Menampilkan dashboard manajemen lapak, pesanan masuk, dan ulasan toko penjual
    public String halamanPenjual(HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        // Mengambil daftar pesanan yang barangnya dimiliki oleh userAktif
        List<Transaksi> pesananMasuk = transaksiRepo.findAll().stream()
                .filter(t -> t.getBarang().getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()))
                .collect(Collectors.toList());

        // Mengambil seluruh daftar barang dagangan milik userAktif
        List<Barang> barangSaya = barangRepo.findAll().stream()
                .filter(b -> b.getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()))
                .collect(Collectors.toList());

        // Mengambil daftar ulasan yang ditujukan kepada toko penjual
        List<Ulasan> ulasanToko = ulasanRepo.findByPenjual(userAktif);
        model.addAttribute("ulasanToko", ulasanToko);

        model.addAttribute("userAktif", userAktif);
        model.addAttribute("pesananMasuk", pesananMasuk);
        model.addAttribute("barangSaya", barangSaya);
        return "dashboard-penjual";
    }

    @PostMapping("/penjual/terima/{idTransaksi}") // Penjual menyetujui ajuan jadwal & titik COD pembeli
    public String penjualTerimaCod(@PathVariable Integer idTransaksi, HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getBarang().getPenjual().getIdPengguna().equals(userAktif.getIdPengguna())) {
            trx.setStatusTransaksi("Menunggu Pertemuan");
            transaksiRepo.save(trx);
        }
        return "redirect:/penjual";
    }

    @PostMapping("/penjual/tolak/{idTransaksi}") // Penjual menolak ajuan COD dan mengembalikan dana escrow ke pembeli
    public String penjualTolakCod(
            @PathVariable Integer idTransaksi,
            @RequestParam(defaultValue = "Jadwal atau titik temu tidak sesuai.") String alasanBatal,
            HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getBarang().getPenjual().getIdPengguna().equals(userAktif.getIdPengguna())) {
            trx.setStatusTransaksi("Batal");
            trx.setAlasanBatal(alasanBatal);
            transaksiRepo.save(trx);

            // Memperbarui objek Pembayaran terkait agar dana dikembalikan (refund)
            pembayaranRepo.findByTransaksi(trx).ifPresent(bayar -> {
                bayar.setStatusPembayaran("Gagal");
                bayar.setStatusDana("Dikembalikan");
                pembayaranRepo.save(bayar);
            });
        }
        return "redirect:/penjual";
    }

    @PostMapping("/penjual/konfirmasi-serah/{idTransaksi}") // Penjual mengonfirmasi telah menyerahkan barang di titik COD
    public String penjualKonfirmasiSerah(@PathVariable Integer idTransaksi, HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getBarang().getPenjual().getIdPengguna().equals(userAktif.getIdPengguna())) {
            trx.setWktKonfirmPenjual(LocalDateTime.now()); // Mencatat waktu serah penjual
            selesaikanTransaksiJikaDuaArah(trx); // Mengecek apakah pembeli juga sudah konfirmasi terima
            transaksiRepo.save(trx);
        }
        return "redirect:/penjual";
    }

    @PostMapping("/transaksi/konfirmasi-terima/{idTransaksi}") // Pembeli mengonfirmasi telah menerima barang dengan baik di titik COD
    public String pembeliKonfirmasiTerima(@PathVariable Integer idTransaksi, HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna())) {
            trx.setWktKonfirmPembeli(LocalDateTime.now()); // Mencatat waktu terima pembeli
            selesaikanTransaksiJikaDuaArah(trx); // Mengecek kelengkapan konfirmasi dua pihak
            transaksiRepo.save(trx);
        }
        return "redirect:/transaksi";
    }

    // [ENCAPSULATION - PRIVATE BUSINESS RULE] Mengenkapsulasi aturan validasi dua arah (dual-confirmation) sebelum mencairkan dana escrow ke penjual
    private void selesaikanTransaksiJikaDuaArah(Transaksi trx) {
        // Transaksi hanya sah selesai jika timestamp konfirmasi penjual DAN pembeli keduanya sudah terisi
        if (trx.getWktKonfirmPenjual() != null && trx.getWktKonfirmPembeli() != null) {
            trx.setStatusTransaksi("Selesai");

            Barang barang = trx.getBarang();
            barang.setStatusListing("Terjual");
            barangRepo.save(barang);

            // Memicu pencairan dana dari penampungan escrow ke saldo dompet penjual
            kreditSaldoPenjualJikaBelum(trx);
        }
    }

    @PostMapping("/transaksi/ulasan/{idTransaksi}") // Menyimpan rating & ulasan pembeli setelah transaksi COD berstatus Selesai
    public String simpanUlasan(
            @PathVariable Integer idTransaksi,
            @RequestParam Integer rating,
            @RequestParam(required = false) String komentar,
            HttpSession session) {

        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        // Memastikan transaksi sudah Selesai, dilakukan oleh pembeli yang sah, dan belum pernah diulas sebelumnya
        if ("Selesai".equalsIgnoreCase(trx.getStatusTransaksi()) &&
            trx.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna()) &&
            ulasanRepo.findByTransaksi(trx).isEmpty()) {

            // [INSTANSIASI & RELASI OBJEK] Membuat objek Ulasan baru yang terhubung ke Transaksi, Pengulas, dan Penjual
            Ulasan ulasan = new Ulasan();
            ulasan.setTransaksi(trx);
            ulasan.setPengulas(userAktif);
            ulasan.setPenjual(trx.getBarang().getPenjual());
            ulasan.setRating(Math.max(1, Math.min(5, rating))); // Membatasi nilai rating di rentang 1 s.d. 5
            ulasan.setKomentar(komentar != null && !komentar.trim().isEmpty() ? komentar.trim() : "Transaksi COD aman & lancar.");
            ulasan.setWaktuUlasan(LocalDateTime.now());
            ulasanRepo.save(ulasan);
        }
        return "redirect:/transaksi";
    }

    // =========================================================================
    // REST API JSON UNTUK FRONTEND SPA (app.js) <-> POSTGRESQL (lokalshop_db)
    // =========================================================================

    // [DTO / DATA TRANSFER OBJECT & INFORMATION HIDING] Memetakan objek Entity Pengguna ke struktur Map JSON aman tanpa menyertakan atribut sensitif 'password'
    private Map<String, Object> toUserDto(Pengguna p) {
        Map<String, Object> map = new HashMap<>(); // [POLYMORPHISM] Objek konkret HashMap direferensikan melalui tipe interface Map
        map.put("id", p.getIdPengguna());
        map.put("nama", p.getNama());
        map.put("email", p.getEmail());
        map.put("nomorTelepon", p.getNomorTelepon());
        map.put("koordinatLokasi", p.getKoordinatLokasi());
        map.put("saldo", p.getSaldo() != null ? p.getSaldo() : BigDecimal.ZERO);
        return map;
    }

    @PostMapping("/api/auth/register") // Endpoint REST API registrasi pengguna baru dari frontend SPA
    @ResponseBody // [REST SERIALIZATION] Menginstruksikan Spring mengubah nilai kembalian Map menjadi format JSON otomatis
    public ResponseEntity<?> apiRegister(@RequestBody Map<String, Object> payload, HttpSession session) {
        // [POLYMORPHISM - WILDCARD GENERIC] ResponseEntity<?> memungkinkan method mengembalikan berbagai tipe objek respons (sukses maupun error) secara dinamis
        String nama = payload.get("nama") != null ? payload.get("nama").toString().trim() : "";
        String email = payload.get("email") != null ? payload.get("email").toString().trim().toLowerCase() : "";
        String password = payload.get("password") != null ? payload.get("password").toString() : "";
        String nomorTelepon = payload.get("nomorTelepon") != null ? payload.get("nomorTelepon").toString().trim() : "-";
        String koordinatLokasi = payload.get("koordinatLokasi") != null ? payload.get("koordinatLokasi").toString().trim() : "-6.5892, 106.8062";

        // Validasi format input pendaftaran
        if (nama.isEmpty() || !email.contains("@") || password.length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("message", "Lengkapi nama, email valid, dan password minimal 6 karakter."));
        }

        // Mengembalikan status HTTP 409 Conflict jika email sudah terpakai
        if (penggunaRepo.findByEmail(email).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Email sudah digunakan, silakan Masuk"));
        }

        // Instansiasi dan persistensi objek Pengguna baru
        Pengguna baru = new Pengguna();
        baru.setNama(nama);
        baru.setEmail(email);
        baru.setPassword(password);
        baru.setNomorTelepon(nomorTelepon);
        baru.setKoordinatLokasi(koordinatLokasi);
        baru.setSaldo(BigDecimal.ZERO);
        Pengguna saved = penggunaRepo.save(baru);

        session.setAttribute("userLogin", saved);
        return ResponseEntity.ok(Map.of("user", toUserDto(saved)));
    }

    @PostMapping("/api/auth/login") // Endpoint REST API autentikasi login JSON
    @ResponseBody
    public ResponseEntity<?> apiLogin(@RequestBody Map<String, Object> payload, HttpSession session) {
        String email = payload.get("email") != null ? payload.get("email").toString().trim().toLowerCase() : "";
        String password = payload.get("password") != null ? payload.get("password").toString() : "";

        Optional<Pengguna> userOpt = penggunaRepo.findByEmail(email);
        if (userOpt.isEmpty() || !userOpt.get().getPassword().equals(password)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Email atau Password salah"));
        }

        Pengguna user = userOpt.get();
        session.setAttribute("userLogin", user);
        return ResponseEntity.ok(Map.of("user", toUserDto(user)));
    }

    @PostMapping("/api/auth/logout") // Endpoint REST API untuk mengakhiri sesi login
    @ResponseBody
    public ResponseEntity<?> apiLogout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.ok(Map.of("message", "Logout berhasil"));
    }

    @GetMapping("/api/auth/me") // Endpoint untuk menyinkronkan profil & saldo terbaru user aktif dari PostgreSQL ke UI
    @ResponseBody
    public ResponseEntity<?> apiMe(HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Belum login"));
        }
        // Mengambil ulang objek Pengguna terbaru dari database agar nilai saldo selalu akurat
        Pengguna fresh = penggunaRepo.findById(sessionUser.getIdPengguna()).orElse(sessionUser);
        session.setAttribute("userLogin", fresh);
        return ResponseEntity.ok(Map.of("user", toUserDto(fresh)));
    }

    @PostMapping("/api/wallet/withdraw") // Endpoint penarikan saldo Dompet LokalShop milik penjual
    @ResponseBody
    public ResponseEntity<?> apiWithdraw(@RequestBody Map<String, Object> payload, HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Silakan login terlebih dahulu"));
        }
        Pengguna user = penggunaRepo.findById(sessionUser.getIdPengguna()).orElseThrow();
        BigDecimal nominal = new BigDecimal(payload.get("nominal").toString());
        // Validasi batas minimal penarikan Rp10.000 dan kecukupan saldo objek user
        if (nominal.compareTo(new BigDecimal("10000")) < 0 || nominal.compareTo(user.getSaldo()) > 0) {
            return ResponseEntity.badRequest().body(Map.of("message", "Nominal penarikan tidak valid atau melebihi saldo."));
        }
        // Mengurangi state atribut saldo pada objek Pengguna lalu menyimpannya kembali ke DB
        user.setSaldo(user.getSaldo().subtract(nominal));
        Pengguna updated = penggunaRepo.save(user);
        session.setAttribute("userLogin", updated);
        return ResponseEntity.ok(Map.of("user", toUserDto(updated)));
    }

    @GetMapping("/api/barang") // Endpoint mengambil seluruh katalog barang dari PostgreSQL dalam format JSON List
    @ResponseBody
    @SuppressWarnings("rawtypes")
    public ResponseEntity<List> apiGetAllBarang() {
        // Mengumpulkan seluruh objek SuperBoost yang masih berstatus Aktif
        List<SuperBoost> activeBoosts = boostRepo.findAll().stream()
                .filter(b -> "Aktif".equalsIgnoreCase(b.getStatusBoost()))
                .collect(Collectors.toList());
        // Mengekstrak ID barang yang sedang di-boost ke dalam struktur Set untuk pencarian cepat O(1)
        Set<Integer> boostedBarangIds = activeBoosts.stream()
                .map(b -> b.getBarang().getIdBarang())
                .collect(Collectors.toSet());

        // [JAVA STREAM & OBJECT MAPPING] Mengubah setiap entitas Barang menjadi objek Map JSON yang dibutuhkan frontend
        List result = barangRepo.findAll().stream().map(b -> {
            String kategori = "Alat Kuliah";
            String desc = b.getDeskripsi() != null ? b.getDeskripsi() : "";
            if (desc.startsWith("[") && desc.contains("] ")) {
                int endIdx = desc.indexOf("] ");
                kategori = desc.substring(1, endIdx);
                desc = desc.substring(endIdx + 2);
            }
            Map<String, Object> item = new HashMap<>();
            item.put("id", b.getIdBarang());
            item.put("name", b.getNamaBarang());
            item.put("price", b.getHarga());
            item.put("category", kategori);
            item.put("condition", b.getKondisiBarang() != null ? b.getKondisiBarang() : "Preloved");
            item.put("description", desc);
            item.put("customImage", b.getFotoBarang());
            item.put("stock", "Tersedia".equalsIgnoreCase(b.getStatusListing()) ? 1 : 0);
            item.put("seller", b.getPenjual().getNama()); // Navigasi relasi objek Barang -> Pengguna
            item.put("sellerEmail", b.getPenjual().getEmail());
            item.put("boosted", boostedBarangIds.contains(b.getIdBarang()));
            item.put("distance", "700 m");
            return (Map) item;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }

    @PostMapping("/api/barang") // Endpoint membuat listing barang baru dari modal Jual Barang di SPA
    @ResponseBody
    public ResponseEntity<?> apiCreateBarang(@RequestBody Map<String, Object> payload, HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Silakan login terlebih dahulu"));
        }
        Pengguna penjual = penggunaRepo.findById(sessionUser.getIdPengguna()).orElseThrow();

        // Instansiasi objek Barang baru dari data JSON yang dikirim frontend
        Barang barang = new Barang();
        barang.setPenjual(penjual);
        barang.setNamaBarang(payload.get("name").toString());
        barang.setHarga(new BigDecimal(payload.get("price").toString()));
        barang.setKondisiBarang(payload.get("condition") != null ? payload.get("condition").toString() : "Preloved");
        String kategori = payload.get("category") != null ? payload.get("category").toString() : "Alat Kuliah";
        String deskripsi = payload.get("description") != null ? payload.get("description").toString() : "";
        barang.setDeskripsi("[" + kategori + "] " + deskripsi);
        barang.setFotoBarang(payload.get("customImage") != null ? payload.get("customImage").toString() : null);
        int stock = payload.get("stock") != null ? Integer.parseInt(payload.get("stock").toString()) : 1;
        barang.setStatusListing(stock > 0 ? "Tersedia" : "Terjual");

        Barang saved = barangRepo.save(barang);
        return ResponseEntity.ok(Map.of("id", saved.getIdBarang(), "message", "Barang tersimpan di database"));
    }

    @PutMapping("/api/barang/{idBarang}") // Endpoint HTTP PUT untuk memperbarui data barang milik penjual
    @ResponseBody
    public ResponseEntity<?> apiUpdateBarang(
            @PathVariable Integer idBarang,
            @RequestBody Map<String, Object> payload,
            HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Silakan login terlebih dahulu"));
        }
        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        if (!barang.getPenjual().getIdPengguna().equals(sessionUser.getIdPengguna())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Bukan pemilik barang"));
        }

        barang.setNamaBarang(payload.get("name").toString());
        barang.setHarga(new BigDecimal(payload.get("price").toString()));
        barang.setKondisiBarang(payload.get("condition") != null ? payload.get("condition").toString() : "Preloved");
        String kategori = payload.get("category") != null ? payload.get("category").toString() : "Alat Kuliah";
        String deskripsi = payload.get("description") != null ? payload.get("description").toString() : "";
        barang.setDeskripsi("[" + kategori + "] " + deskripsi);
        if (payload.get("customImage") != null) {
            barang.setFotoBarang(payload.get("customImage").toString());
        }
        int stock = payload.get("stock") != null ? Integer.parseInt(payload.get("stock").toString()) : 1;
        barang.setStatusListing(stock > 0 ? "Tersedia" : "Terjual");

        barangRepo.save(barang);
        return ResponseEntity.ok(Map.of("message", "Barang berhasil diperbarui"));
    }

    @DeleteMapping("/api/barang/{idBarang}") // Endpoint HTTP DELETE untuk menghapus barang dari database
    @ResponseBody
    public ResponseEntity<?> apiDeleteBarang(@PathVariable Integer idBarang, HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Silakan login terlebih dahulu"));
        }
        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        if (!barang.getPenjual().getIdPengguna().equals(sessionUser.getIdPengguna())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Bukan pemilik barang"));
        }
        boolean adaTransaksi = transaksiRepo.findAll().stream()
                .anyMatch(t -> t.getBarang().getIdBarang().equals(idBarang));
        if (adaTransaksi) {
            return ResponseEntity.badRequest().body(Map.of("message", "Barang memiliki riwayat transaksi COD dan tidak dapat dihapus."));
        }
        List<SuperBoost> boosts = boostRepo.findAll().stream()
                .filter(b -> b.getBarang().getIdBarang().equals(idBarang))
                .collect(Collectors.toList());
        if (!boosts.isEmpty()) boostRepo.deleteAll(boosts);
        barangRepo.delete(barang);
        return ResponseEntity.ok(Map.of("message", "Barang berhasil dihapus"));
    }

    @PostMapping("/api/barang/{idBarang}/boost") // Endpoint aktivasi Super Boost menggunakan saldo Dompet LokalShop
    @ResponseBody
    public ResponseEntity<?> apiBoostBarang(@PathVariable Integer idBarang, HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Silakan login terlebih dahulu"));
        }
        Pengguna user = penggunaRepo.findById(sessionUser.getIdPengguna()).orElseThrow();
        BigDecimal fee = new BigDecimal("5000");
        if (user.getSaldo().compareTo(fee) < 0) {
            return ResponseEntity.badRequest().body(Map.of("message", "Saldo Dompet LokalShop tidak cukup."));
        }
        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        // Memotong saldo penjual sebesar Rp5.000 untuk biaya promosi
        user.setSaldo(user.getSaldo().subtract(fee));
        Pengguna updatedUser = penggunaRepo.save(user);
        session.setAttribute("userLogin", updatedUser);

        // Membuat objek SuperBoost aktif selama 72 jam
        SuperBoost boost = new SuperBoost();
        boost.setBarang(barang);
        boost.setDurasiJam(72);
        boost.setHargaBoost(fee);
        boost.setWaktuMulai(LocalDateTime.now());
        boost.setWaktuSelesai(LocalDateTime.now().plusHours(72));
        boost.setStatusBoost("Aktif");
        boostRepo.save(boost);

        return ResponseEntity.ok(Map.of("user", toUserDto(updatedUser), "message", "Super Boost aktif!"));
    }

    // =========================================================================
    // REST API TRANSAKSI COD & KREDIT OTOMATIS KE SALDO PENJUAL (POSTGRESQL)
    // =========================================================================

    // [OBJECT GRAPH SERIALIZATION] Menggabungkan 4 objek terelasi (Transaksi, Barang, Pengguna pembeli, Pengguna penjual) menjadi 1 struktur DTO JSON untuk frontend
    private Map<String, Object> toOrderDto(Transaksi t) {
        Barang b = t.getBarang();
        Pengguna pembeli = t.getPembeli();
        Pengguna penjual = b.getPenjual();

        // Memetakan status database ke label status antarmuka UI
        String statusUi = t.getStatusTransaksi();
        if ("Pengajuan".equalsIgnoreCase(statusUi)) statusUi = "Menunggu Konfirmasi";
        else if ("Menunggu Pertemuan".equalsIgnoreCase(statusUi)) statusUi = "Menunggu Titik Temu COD";
        else if ("Batal".equalsIgnoreCase(statusUi)) statusUi = "Ditolak";

        String kategori = "Alat Kuliah";
        String desc = b.getDeskripsi() != null ? b.getDeskripsi() : "";
        if (desc.startsWith("[") && desc.contains("] ")) {
            int endIdx = desc.indexOf("] ");
            kategori = desc.substring(1, endIdx);
            desc = desc.substring(endIdx + 2);
        }

        // Menyusun sub-objek JSON produk yang dibeli
        Map<String, Object> productMap = new HashMap<>();
        productMap.put("id", b.getIdBarang());
        productMap.put("name", b.getNamaBarang());
        productMap.put("price", b.getHarga());
        productMap.put("category", kategori);
        productMap.put("condition", b.getKondisiBarang() != null ? b.getKondisiBarang() : "Preloved");
        productMap.put("description", desc);
        productMap.put("customImage", b.getFotoBarang());
        productMap.put("stock", "Tersedia".equalsIgnoreCase(b.getStatusListing()) ? 1 : 0);
        productMap.put("seller", penjual.getNama());
        productMap.put("sellerEmail", penjual.getEmail());

        // [METHOD REFERENCE] Menggunakan Pembayaran::getStatusDana untuk mengambil status dana escrow dari Optional<Pembayaran>
        String statusDana = pembayaranRepo.findByTransaksi(t)
                .map(Pembayaran::getStatusDana)
                .orElse("Ditahan");

        // Menyusun objek utama JSON pesanan COD
        Map<String, Object> map = new HashMap<>();
        map.put("dbId", t.getIdTransaksi());
        map.put("id", t.getKodePengajuan() != null ? t.getKodePengajuan() : ("LS-2026-" + String.format("%04d", t.getIdTransaksi())));
        map.put("product", productMap);
        map.put("buyerName", pembeli.getNama());
        map.put("buyerEmail", pembeli.getEmail());
        map.put("sellerName", penjual.getNama());
        map.put("sellerEmail", penjual.getEmail());
        map.put("status", statusUi);
        map.put("settledToSeller", "Diteruskan".equalsIgnoreCase(statusDana));
        map.put("place", t.getCodPoint() != null && t.getCodPoint().getNamaTitik() != null
             ? t.getCodPoint().getNamaTitik()
             : "Gerbang Utama SV IPB Pajajaran");
        LocalDateTime wkt = t.getWaktuPertemuan() != null ? t.getWaktuPertemuan() : LocalDateTime.now().plusDays(1);
        map.put("date", wkt.toLocalDate().toString());
        map.put("time", wkt.toLocalTime().toString().substring(0, 5));
        return map;
    }

    // [IDEMPOTENT ESCROW SETTLEMENT] Method privat yang menjamin dana penjualan diteruskan ke saldo penjual tepat satu kali (mencegah pengkreditan ganda)
    private void kreditSaldoPenjualJikaBelum(Transaksi trx) {
        Optional<Pembayaran> bayarOpt = pembayaranRepo.findByTransaksi(trx);
        // [LAMBDA EXPRESSION] Jika entitas Pembayaran belum ada, otomatis buatkan instans baru lewat orElseGet()
        Pembayaran bayar = bayarOpt.orElseGet(() -> {
            Pembayaran baru = new Pembayaran();
            baru.setTransaksi(trx);
            baru.setMetodePembayaran("QRIS");
            baru.setNominal(trx.getTotalHarga() != null ? trx.getTotalHarga() : trx.getBarang().getHarga());
            baru.setStatusPembayaran("Berhasil");
            baru.setStatusDana("Ditahan");
            return pembayaranRepo.save(baru);
        });

        // Cek guard idempoten: hanya cairkan saldo jika statusDana belum "Diteruskan"
        if (!"Diteruskan".equalsIgnoreCase(bayar.getStatusDana())) {
            bayar.setStatusPembayaran("Berhasil");
            bayar.setStatusDana("Diteruskan");
            if (bayar.getWaktuBayar() == null) {
                bayar.setWaktuBayar(LocalDateTime.now());
            }
            pembayaranRepo.save(bayar);

            // Mengambil objek Pengguna (penjual) pemilik barang dan menambahkan harga barang ke atribut saldonya
            Pengguna penjual = penggunaRepo.findById(trx.getBarang().getPenjual().getIdPengguna()).orElseThrow();
            BigDecimal hargaBarang = trx.getBarang().getHarga() != null ? trx.getBarang().getHarga() : BigDecimal.ZERO;
            penjual.setSaldo(penjual.getSaldo().add(hargaBarang));
            penggunaRepo.save(penjual);
        }
    }

    @GetMapping("/api/transaksi") // Endpoint mengambil seluruh daftar transaksi COD dari database
    @ResponseBody
    @SuppressWarnings("rawtypes")
    public ResponseEntity<List> apiGetAllTransaksi() {
        List result = transaksiRepo.findAll().stream()
                .map(t -> (Map) toOrderDto(t))
                .collect(Collectors.toList());
        return ResponseEntity.ok(result);
    }

    @PostMapping("/api/transaksi") // Endpoint checkout pembeli: membuat Transaksi, menahan dana di Pembayaran escrow, dan menandai Barang Terjual
    @ResponseBody
    public ResponseEntity<?> apiCreateTransaksi(@RequestBody Map<String, Object> payload) {
        try {
            Integer idBarang = Integer.parseInt(payload.get("idBarang").toString());
            String buyerEmail = payload.get("buyerEmail").toString().trim().toLowerCase();
            String metode = payload.get("metode") != null ? payload.get("metode").toString() : "QRIS";

            // Mengambil objek entitas Barang dan Pengguna pembeli dari database
            Barang barang = barangRepo.findById(idBarang)
                    .orElseThrow(() -> new RuntimeException("Barang ID " + idBarang + " tidak ditemukan"));
            Pengguna pembeli = penggunaRepo.findByEmail(buyerEmail)
                    .orElseThrow(() -> new RuntimeException("Pembeli email " + buyerEmail + " tidak ditemukan di database"));

            // Jika pembayaran memakai Dompet LokalShop, langsung kurangi saldo objek pembeli
            if ("Dompet LokalShop".equalsIgnoreCase(metode)) {
                BigDecimal total = barang.getHarga().add(new BigDecimal("2000"));
                if (pembeli.getSaldo() == null || pembeli.getSaldo().compareTo(total) < 0) {
                    return ResponseEntity.badRequest().body(Map.of("message", "Saldo Dompet LokalShop tidak mencukupi."));
                }
                pembeli.setSaldo(pembeli.getSaldo().subtract(total));
                penggunaRepo.save(pembeli);
            }

            // Mengambil titik COD default atau membuatkannya jika tabel cod_point masih kosong
            List<CodPoint> points = codPointRepo.findAll();
            CodPoint cp;
            if (points.isEmpty()) {
                CodPoint baruCp = new CodPoint();
                baruCp.setNamaTitik("Gerbang Utama SV IPB Pajajaran");
                baruCp.setAlamat("Jl. Kumbang No.14, Babakan, Bogor Tengah");
                baruCp.setKoordinatLokasi("-6.5892, 106.8062");
                cp = codPointRepo.save(baruCp);
            } else {
                cp = points.get(0);
            }

            BigDecimal biayaLayanan = new BigDecimal("2000.00");
            BigDecimal totalBayar = barang.getHarga().add(biayaLayanan);

            // Menginstansiasi dan menyimpan objek Transaksi baru
            Transaksi trx = new Transaksi();
            trx.setBarang(barang);
            trx.setPembeli(pembeli);
            trx.setCodPoint(cp);
            trx.setKodePengajuan("LS-2026-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
            trx.setJumlahBarang(1);
            trx.setBiayaLayanan(biayaLayanan);
            trx.setTotalHarga(totalBayar);
            trx.setStatusTransaksi("Pengajuan");
            trx.setWaktuPertemuan(LocalDateTime.now().plusDays(1).withHour(16).withMinute(30));
            Transaksi savedTrx = transaksiRepo.save(trx);

            // Menginstansiasi dan menyimpan objek Pembayaran dengan status escrow "Ditahan"
            Pembayaran bayar = new Pembayaran();
            bayar.setTransaksi(savedTrx);
            bayar.setMetodePembayaran(metode);
            bayar.setNominal(totalBayar);
            bayar.setStatusPembayaran("Berhasil");
            bayar.setStatusDana("Ditahan");
            bayar.setWaktuBayar(LocalDateTime.now());
            pembayaranRepo.save(bayar);

            // Mengubah status objek Barang menjadi "Terjual" agar tidak muncul lagi sebagai stok aktif saat halaman di-refresh
            barang.setStatusListing("Terjual");
            barangRepo.save(barang);

            return ResponseEntity.ok(toOrderDto(savedTrx));
        } catch (Exception e) { // [EXCEPTION HANDLING & ROOT CAUSE UNWRAPPING] Menelusuri rantai penyebab error hingga ke pesan database terdalam
            e.printStackTrace();
            Throwable root = e;
            while (root.getCause() != null) root = root.getCause();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Error server: " + root.getMessage()));
        }
    }

    @PutMapping("/api/transaksi/{idTransaksi}/status") // Endpoint perubahan siklus hidup (state) transaksi COD dan pencairan dana penjual
    @ResponseBody
    public ResponseEntity<?> apiUpdateStatusTransaksi(
            @PathVariable Integer idTransaksi,
            @RequestBody Map<String, Object> payload) {
        try {
            Transaksi trx = transaksiRepo.findById(idTransaksi)
                    .orElseThrow(() -> new RuntimeException("Transaksi tidak ditemukan"));
            String status = payload.get("status").toString();

            // [STATE MACHINE] Memetakan perubahan status dari UI ke status standar di database
            if ("Menunggu Titik Temu COD".equalsIgnoreCase(status)
                    || "Jadwal COD Disepakati".equalsIgnoreCase(status)
                    || "Menunggu Konfirmasi Pembeli".equalsIgnoreCase(status)) {
                trx.setStatusTransaksi("Menunggu Pertemuan");
            } else if ("Ditolak".equalsIgnoreCase(status) || "Batal".equalsIgnoreCase(status)) {
                trx.setStatusTransaksi("Batal");
            } else if ("Selesai".equalsIgnoreCase(status)) {
                trx.setStatusTransaksi("Selesai");
            } else {
                trx.setStatusTransaksi("Pengajuan");
            }

            // Menyimpan alasan pembatalan jika transaksi ditolak/dibatalkan
            if (payload.get("alasanBatal") != null) {
                trx.setAlasanBatal(payload.get("alasanBatal").toString());
            }
            // Memperbarui jadwal pertemuan jika ada penyesuaian tanggal dan jam COD
            if (payload.get("date") != null && payload.get("time") != null) {
                trx.setWaktuPertemuan(LocalDateTime.parse(payload.get("date") + "T" + payload.get("time") + ":00"));
            }

            // Menjalankan aksi spesifik sesuai transisi status pesanan
            if ("Menunggu Konfirmasi Pembeli".equalsIgnoreCase(status)) {
                trx.setWktKonfirmPenjual(LocalDateTime.now());
            } else if ("Selesai".equalsIgnoreCase(status)) {
                trx.setWktKonfirmPembeli(LocalDateTime.now());
                // Mencairkan dana hasil penjualan ke saldo Dompet LokalShop milik penjual
                kreditSaldoPenjualJikaBelum(trx);
            } else if ("Ditolak".equalsIgnoreCase(status) || "Batal".equalsIgnoreCase(status)) {
                // Mengembalikan ketersediaan stok barang menjadi Tersedia jika pesanan ditolak/batal
                Barang b = trx.getBarang();
                b.setStatusListing("Tersedia");
                barangRepo.save(b);
                // Mengubah status dana escrow menjadi Dikembalikan ke pembeli
                pembayaranRepo.findByTransaksi(trx).ifPresent(bayar -> {
                    bayar.setStatusPembayaran("Gagal");
                    bayar.setStatusDana("Dikembalikan");
                    pembayaranRepo.save(bayar);
                });
            }

            Transaksi updated = transaksiRepo.save(trx);
            return ResponseEntity.ok(toOrderDto(updated));
        } catch (Exception e) {
            e.printStackTrace();
            Throwable root = e;
            while (root.getCause() != null) root = root.getCause();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Error update status: " + root.getMessage()));
        }
    }

    @GetMapping("/api/pengguna/by-email") // Endpoint untuk mengambil data & saldo terkini milik akun tertentu berdasarkan email
    @ResponseBody
    public ResponseEntity<?> apiGetPenggunaByEmail(@RequestParam String email) {
        Optional<Pengguna> opt = penggunaRepo.findByEmail(email.trim().toLowerCase());
        if (opt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Pengguna tidak ditemukan"));
        }
        return ResponseEntity.ok(Map.of("user", toUserDto(opt.get())));
    }
}