package com.example.lokalshop.controller;

import com.example.lokalshop.model.*;
import com.example.lokalshop.repository.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Controller
public class LokalShopController {

    private final BarangRepository barangRepo;
    private final CodPointRepository codPointRepo;
    private final PenggunaRepository penggunaRepo;
    private final TransaksiRepository transaksiRepo;
    private final SuperBoostRepository boostRepo;
    private final PembayaranRepository pembayaranRepo;
    private final UlasanRepository ulasanRepo;

    public LokalShopController(
            BarangRepository barangRepo,
            CodPointRepository codPointRepo,
            PenggunaRepository penggunaRepo,
            TransaksiRepository transaksiRepo,
            SuperBoostRepository boostRepo,
            PembayaranRepository pembayaranRepo,
            UlasanRepository ulasanRepo) {
        this.barangRepo = barangRepo;
        this.codPointRepo = codPointRepo;
        this.penggunaRepo = penggunaRepo;
        this.transaksiRepo = transaksiRepo;
        this.boostRepo = boostRepo;
        this.pembayaranRepo = pembayaranRepo;
        this.ulasanRepo = ulasanRepo;
    }

    // ==========================================
    // HALAMAN UTAMA (UI BARU DARI STATIC/INDEX.HTML)
    // ==========================================

    @GetMapping("/")
    public String halamanUtama() {
        return "forward:/index.html";
    }

    // ==========================================
    // BAGIAN AUTENTIKASI (LOGIN, REGISTER, LOGOUT)
    // ==========================================

    @GetMapping("/login")
    public String halamanLogin(HttpSession session) {
        if (session.getAttribute("userLogin") != null) {
            return "redirect:/";
        }
        return "login";
    }

    @PostMapping("/login")
    public String prosesLogin(
            @RequestParam String email,
            @RequestParam String password,
            HttpSession session,
            RedirectAttributes redirectAttrs) {

        Optional<Pengguna> userOpt = penggunaRepo.findByEmail(email);
        if (userOpt.isPresent() && userOpt.get().getPassword().equals(password)) {
            session.setAttribute("userLogin", userOpt.get());
            return "redirect:/";
        }
        redirectAttrs.addFlashAttribute("error", "Email atau password salah!");
        return "redirect:/login";
    }

    @PostMapping("/register")
    public String prosesRegister(
            @RequestParam String nama,
            @RequestParam String email,
            @RequestParam String nomorTelepon,
            @RequestParam String password,
            @RequestParam String koordinatLokasi,
            HttpSession session,
            RedirectAttributes redirectAttrs) {

        if (penggunaRepo.findByEmail(email).isPresent()) {
            redirectAttrs.addFlashAttribute("error", "Email sudah terdaftar, silakan langsung masuk.");
            return "redirect:/login";
        }

        Pengguna baru = new Pengguna();
        baru.setNama(nama);
        baru.setEmail(email);
        baru.setNomorTelepon(nomorTelepon);
        baru.setPassword(password);
        baru.setKoordinatLokasi(koordinatLokasi);
        baru.setSaldo(BigDecimal.ZERO);
        Pengguna saved = penggunaRepo.save(baru);

        session.setAttribute("userLogin", saved);
        return "redirect:/";
    }

    @GetMapping("/logout")
    public String prosesLogout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }

    // ==========================================
    // BAGIAN KATALOG & LISTING BARANG
    // ==========================================

    @GetMapping("/barang/tambah")
    public String formTambahBarang(HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";
        model.addAttribute("userAktif", userAktif);
        return "tambah-barang";
    }

    @PostMapping("/barang/simpan")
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

        Pengguna penjual = (Pengguna) session.getAttribute("userLogin");
        if (penjual == null) return "redirect:/login";

        if (fotoFile == null || fotoFile.isEmpty()) {
            redirectAttrs.addFlashAttribute("error", "Foto barang wajib diunggah!");
            return "redirect:/barang/tambah";
        }

        Barang barang = new Barang();
        barang.setPenjual(penjual);
        barang.setNamaBarang(namaBarang);
        barang.setHarga(harga);
        barang.setKondisiBarang(kondisiBarang);
        barang.setDeskripsi("[" + kategori + "] " + deskripsi);

        try {
            String contentType = fotoFile.getContentType() != null ? fotoFile.getContentType() : "image/jpeg";
            String base64Image = Base64.getEncoder().encodeToString(fotoFile.getBytes());
            barang.setFotoBarang("data:" + contentType + ";base64," + base64Image);
        } catch (Exception e) {
            redirectAttrs.addFlashAttribute("error", "Gagal memproses file foto. Coba gunakan gambar lain.");
            return "redirect:/barang/tambah";
        }

        if (aktifkanBoost != null && aktifkanBoost) {
            barang.setStatusListing("Menunggu Pembayaran");
            Barang savedBarang = barangRepo.save(barang);

            SuperBoost boost = new SuperBoost();
            boost.setBarang(savedBarang);
            boost.setDurasiJam(24);
            boost.setHargaBoost(new BigDecimal("5000.00"));
            boost.setWaktuMulai(LocalDateTime.now());
            boost.setWaktuSelesai(LocalDateTime.now().plusHours(24));
            boost.setStatusBoost("Pending");
            SuperBoost savedBoost = boostRepo.save(boost);

            return "redirect:/boost/pembayaran/" + savedBoost.getIdBoost();
        } else {
            barang.setStatusListing("Tersedia");
            barangRepo.save(barang);
            return "redirect:/";
        }
    }

    // ==========================================
    // BAGIAN EDIT & HAPUS BARANG (CRUD)
    // ==========================================

    @GetMapping("/barang/edit/{idBarang}")
    public String formEditBarang(@PathVariable Integer idBarang, HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        if (!barang.getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()) ||
            "Terjual".equalsIgnoreCase(barang.getStatusListing())) {
            return "redirect:/penjual";
        }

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

    @PostMapping("/barang/update/{idBarang}")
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
        if (!barang.getPenjual().getIdPengguna().equals(penjual.getIdPengguna())) {
            return "redirect:/penjual";
        }

        barang.setNamaBarang(namaBarang);
        barang.setHarga(harga);
        barang.setKondisiBarang(kondisiBarang);
        barang.setDeskripsi("[" + kategori + "] " + deskripsi);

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

        barangRepo.save(barang);
        redirectAttrs.addFlashAttribute("sukses", "Data barang berhasil diperbarui!");
        return "redirect:/penjual";
    }

    @PostMapping("/barang/hapus/{idBarang}")
    public String hapusBarang(@PathVariable Integer idBarang, HttpSession session, RedirectAttributes redirectAttrs) {
        Pengguna penjual = (Pengguna) session.getAttribute("userLogin");
        if (penjual == null) return "redirect:/login";

        Barang barang = barangRepo.findById(idBarang).orElseThrow();
        if (!barang.getPenjual().getIdPengguna().equals(penjual.getIdPengguna())) {
            return "redirect:/penjual";
        }

        boolean adaTransaksi = transaksiRepo.findAll().stream()
                .anyMatch(t -> t.getBarang().getIdBarang().equals(idBarang));
        if (adaTransaksi) {
            redirectAttrs.addFlashAttribute("error", "Barang tidak dapat dihapus karena sudah memiliki riwayat transaksi COD.");
            return "redirect:/penjual";
        }

        List<SuperBoost> boosts = boostRepo.findAll().stream()
                .filter(b -> b.getBarang().getIdBarang().equals(idBarang))
                .collect(Collectors.toList());
        if (!boosts.isEmpty()) {
            boostRepo.deleteAll(boosts);
        }

        barangRepo.delete(barang);
        redirectAttrs.addFlashAttribute("sukses", "Barang berhasil dihapus dari lapak!");
        return "redirect:/penjual";
    }

    @GetMapping("/boost/pembayaran/{idBoost}")
    public String halamanPembayaranBoost(@PathVariable Integer idBoost, HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";
        SuperBoost boost = boostRepo.findById(idBoost).orElseThrow();
        model.addAttribute("userAktif", userAktif);
        model.addAttribute("boost", boost);
        return "pembayaran-boost";
    }

    @PostMapping("/boost/bayar/{idBoost}")
    public String prosesBayarBoost(@PathVariable Integer idBoost) {
        SuperBoost boost = boostRepo.findById(idBoost).orElseThrow();
        boost.setStatusBoost("Aktif");
        boost.setWaktuMulai(LocalDateTime.now());
        boost.setWaktuSelesai(LocalDateTime.now().plusHours(24));
        boostRepo.save(boost);

        Barang barang = boost.getBarang();
        barang.setStatusListing("Tersedia");
        barangRepo.save(barang);

        return "redirect:/";
    }

    // ==========================================
    // BAGIAN TRANSAKSI PEMBELI & PENJUAL (QRIS)
    // ==========================================

    @GetMapping("/transaksi/ajukan/{idBarang}")
    public String formPengajuan(
            @PathVariable Integer idBarang,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lon,
            HttpSession session,
            Model model) {

        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Barang barang = barangRepo.findById(idBarang).orElseThrow();

        if (barang.getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()) ||
            !"Tersedia".equalsIgnoreCase(barang.getStatusListing())) {
            return "redirect:/";
        }

        List<CodPoint> semuaTitik = codPointRepo.findAll();

        String koordinatAktif = (lat != null && lon != null) 
                ? lat + ", " + lon 
                : userAktif.getKoordinatLokasi();

        CodPoint codPointTerpilih = cariCodPointTerdekat(koordinatAktif, semuaTitik);

        model.addAttribute("userAktif", userAktif);
        model.addAttribute("barang", barang);
        model.addAttribute("codPointTerpilih", codPointTerpilih);
        model.addAttribute("koordinatPembeli", koordinatAktif);
        return "form-pengajuan";
    }

    private CodPoint cariCodPointTerdekat(String koordUser, List<CodPoint> daftarTitik) {
        if (daftarTitik.isEmpty()) return new CodPoint();
        try {
            String[] partsUser = koordUser.split(",");
            double lat1 = Double.parseDouble(partsUser[0].trim());
            double lon1 = Double.parseDouble(partsUser[1].trim());

            CodPoint terdekat = daftarTitik.get(0);
            double jarakTerpendek = Double.MAX_VALUE;

            for (CodPoint titik : daftarTitik) {
                String[] partsTitik = titik.getKoordinatLokasi().split(",");
                double lat2 = Double.parseDouble(partsTitik[0].trim());
                double lon2 = Double.parseDouble(partsTitik[1].trim());

                double dLat = Math.toRadians(lat2 - lat1);
                double dLon = Math.toRadians(lon2 - lon1);
                double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                           Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                           Math.sin(dLon / 2) * Math.sin(dLon / 2);
                double jarak = 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

                if (jarak < jarakTerpendek) {
                    jarakTerpendek = jarak;
                    terdekat = titik;
                }
            }
            return terdekat;
        } catch (Exception e) {
            return daftarTitik.get(0);
        }
    }

    @PostMapping("/transaksi/simpan")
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

        Transaksi trx = new Transaksi();
        trx.setBarang(barang);
        trx.setPembeli(pembeli);
        trx.setCodPoint(codPoint);
        trx.setKodePengajuan("TRX-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        trx.setJumlahBarang(1);
        trx.setBiayaLayanan(biayaLayanan);
        trx.setTotalHarga(totalBayar);
        trx.setStatusTransaksi("Pengajuan");
        trx.setWaktuPertemuan(LocalDateTime.parse(waktuPertemuan));
        Transaksi savedTrx = transaksiRepo.save(trx);

        Pembayaran bayar = new Pembayaran();
        bayar.setTransaksi(savedTrx);
        bayar.setMetodePembayaran("QRIS");
        bayar.setNominal(totalBayar);
        bayar.setStatusPembayaran("Pending");
        bayar.setStatusDana("Ditahan");
        pembayaranRepo.save(bayar);

        return "redirect:/transaksi";
    }

    @GetMapping("/transaksi")
    public String halamanRiwayatCod(HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        List<Transaksi> transaksiPembeli = transaksiRepo.findAll().stream()
                .filter(t -> t.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna()))
                .collect(Collectors.toList());

        Map<Integer, String> statusBayarMap = new HashMap<>();
        for (Transaksi t : transaksiPembeli) {
            pembayaranRepo.findByTransaksi(t).ifPresent(b ->
                statusBayarMap.put(t.getIdTransaksi(), b.getStatusPembayaran())
            );
        }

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

    @GetMapping("/transaksi/bayar/{idTransaksi}")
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

    @PostMapping("/transaksi/bayar/{idTransaksi}")
    public String prosesBayarQris(@PathVariable Integer idTransaksi, HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna())) {
            pembayaranRepo.findByTransaksi(trx).ifPresent(bayar -> {
                bayar.setStatusPembayaran("Berhasil");
                bayar.setStatusDana("Ditahan");
                bayar.setWaktuBayar(LocalDateTime.now());
                pembayaranRepo.save(bayar);
            });

            Barang barang = trx.getBarang();
            barang.setStatusListing("Terjual");
            barangRepo.save(barang);
        }
        return "redirect:/transaksi";
    }

    @GetMapping("/penjual")
    public String halamanPenjual(HttpSession session, Model model) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        List<Transaksi> pesananMasuk = transaksiRepo.findAll().stream()
                .filter(t -> t.getBarang().getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()))
                .collect(Collectors.toList());

        List<Barang> barangSaya = barangRepo.findAll().stream()
                .filter(b -> b.getPenjual().getIdPengguna().equals(userAktif.getIdPengguna()))
                .collect(Collectors.toList());

        List<Ulasan> ulasanToko = ulasanRepo.findByPenjual(userAktif);
        model.addAttribute("ulasanToko", ulasanToko);

        model.addAttribute("userAktif", userAktif);
        model.addAttribute("pesananMasuk", pesananMasuk);
        model.addAttribute("barangSaya", barangSaya);
        return "dashboard-penjual";
    }

    @PostMapping("/penjual/terima/{idTransaksi}")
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

    @PostMapping("/penjual/tolak/{idTransaksi}")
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

            pembayaranRepo.findByTransaksi(trx).ifPresent(bayar -> {
                bayar.setStatusPembayaran("Gagal");
                bayar.setStatusDana("Dikembalikan");
                pembayaranRepo.save(bayar);
            });
        }
        return "redirect:/penjual";
    }

    @PostMapping("/penjual/konfirmasi-serah/{idTransaksi}")
    public String penjualKonfirmasiSerah(@PathVariable Integer idTransaksi, HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getBarang().getPenjual().getIdPengguna().equals(userAktif.getIdPengguna())) {
            trx.setWktKonfirmPenjual(LocalDateTime.now());
            selesaikanTransaksiJikaDuaArah(trx);
            transaksiRepo.save(trx);
        }
        return "redirect:/penjual";
    }

    @PostMapping("/transaksi/konfirmasi-terima/{idTransaksi}")
    public String pembeliKonfirmasiTerima(@PathVariable Integer idTransaksi, HttpSession session) {
        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if (trx.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna())) {
            trx.setWktKonfirmPembeli(LocalDateTime.now());
            selesaikanTransaksiJikaDuaArah(trx);
            transaksiRepo.save(trx);
        }
        return "redirect:/transaksi";
    }

    private void selesaikanTransaksiJikaDuaArah(Transaksi trx) {
        if (trx.getWktKonfirmPenjual() != null && trx.getWktKonfirmPembeli() != null) {
            trx.setStatusTransaksi("Selesai");

            Barang barang = trx.getBarang();
            barang.setStatusListing("Terjual");
            barangRepo.save(barang);

            kreditSaldoPenjualJikaBelum(trx);
        }
    }

    @PostMapping("/transaksi/ulasan/{idTransaksi}")
    public String simpanUlasan(
            @PathVariable Integer idTransaksi,
            @RequestParam Integer rating,
            @RequestParam(required = false) String komentar,
            HttpSession session) {

        Pengguna userAktif = (Pengguna) session.getAttribute("userLogin");
        if (userAktif == null) return "redirect:/login";

        Transaksi trx = transaksiRepo.findById(idTransaksi).orElseThrow();
        if ("Selesai".equalsIgnoreCase(trx.getStatusTransaksi()) &&
            trx.getPembeli().getIdPengguna().equals(userAktif.getIdPengguna()) &&
            ulasanRepo.findByTransaksi(trx).isEmpty()) {

            Ulasan ulasan = new Ulasan();
            ulasan.setTransaksi(trx);
            ulasan.setPengulas(userAktif);
            ulasan.setPenjual(trx.getBarang().getPenjual());
            ulasan.setRating(Math.max(1, Math.min(5, rating)));
            ulasan.setKomentar(komentar != null && !komentar.trim().isEmpty() ? komentar.trim() : "Transaksi COD aman & lancar.");
            ulasan.setWaktuUlasan(LocalDateTime.now());
            ulasanRepo.save(ulasan);
        }
        return "redirect:/transaksi";
    }

    // =========================================================================
    // REST API JSON UNTUK FRONTEND SPA (app.js) <-> POSTGRESQL (lokalshop_db)
    // =========================================================================

    private Map<String, Object> toUserDto(Pengguna p) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", p.getIdPengguna());
        map.put("nama", p.getNama());
        map.put("email", p.getEmail());
        map.put("nomorTelepon", p.getNomorTelepon());
        map.put("koordinatLokasi", p.getKoordinatLokasi());
        map.put("saldo", p.getSaldo() != null ? p.getSaldo() : BigDecimal.ZERO);
        return map;
    }

    @PostMapping("/api/auth/register")
    @ResponseBody
    public ResponseEntity<?> apiRegister(@RequestBody Map<String, Object> payload, HttpSession session) {
        String nama = payload.get("nama") != null ? payload.get("nama").toString().trim() : "";
        String email = payload.get("email") != null ? payload.get("email").toString().trim().toLowerCase() : "";
        String password = payload.get("password") != null ? payload.get("password").toString() : "";
        String nomorTelepon = payload.get("nomorTelepon") != null ? payload.get("nomorTelepon").toString().trim() : "-";
        String koordinatLokasi = payload.get("koordinatLokasi") != null ? payload.get("koordinatLokasi").toString().trim() : "-6.5892, 106.8062";

        if (nama.isEmpty() || !email.contains("@") || password.length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("message", "Lengkapi nama, email valid, dan password minimal 6 karakter."));
        }

        if (penggunaRepo.findByEmail(email).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("message", "Email sudah digunakan, silakan Masuk"));
        }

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

    @PostMapping("/api/auth/login")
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

    @PostMapping("/api/auth/logout")
    @ResponseBody
    public ResponseEntity<?> apiLogout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.ok(Map.of("message", "Logout berhasil"));
    }

    @GetMapping("/api/auth/me")
    @ResponseBody
    public ResponseEntity<?> apiMe(HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Belum login"));
        }
        Pengguna fresh = penggunaRepo.findById(sessionUser.getIdPengguna()).orElse(sessionUser);
        session.setAttribute("userLogin", fresh);
        return ResponseEntity.ok(Map.of("user", toUserDto(fresh)));
    }

    @PostMapping("/api/wallet/withdraw")
    @ResponseBody
    public ResponseEntity<?> apiWithdraw(@RequestBody Map<String, Object> payload, HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Silakan login terlebih dahulu"));
        }
        Pengguna user = penggunaRepo.findById(sessionUser.getIdPengguna()).orElseThrow();
        BigDecimal nominal = new BigDecimal(payload.get("nominal").toString());
        if (nominal.compareTo(new BigDecimal("10000")) < 0 || nominal.compareTo(user.getSaldo()) > 0) {
            return ResponseEntity.badRequest().body(Map.of("message", "Nominal penarikan tidak valid atau melebihi saldo."));
        }
        user.setSaldo(user.getSaldo().subtract(nominal));
        Pengguna updated = penggunaRepo.save(user);
        session.setAttribute("userLogin", updated);
        return ResponseEntity.ok(Map.of("user", toUserDto(updated)));
    }

    @GetMapping("/api/barang")
    @ResponseBody
    @SuppressWarnings("rawtypes")
    public ResponseEntity<List> apiGetAllBarang() {
        List<SuperBoost> activeBoosts = boostRepo.findAll().stream()
                .filter(b -> "Aktif".equalsIgnoreCase(b.getStatusBoost()))
                .collect(Collectors.toList());
        Set<Integer> boostedBarangIds = activeBoosts.stream()
                .map(b -> b.getBarang().getIdBarang())
                .collect(Collectors.toSet());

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
            item.put("seller", b.getPenjual().getNama());
            item.put("sellerEmail", b.getPenjual().getEmail());
            item.put("boosted", boostedBarangIds.contains(b.getIdBarang()));
            item.put("distance", "700 m");
            return (Map) item;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }

    @PostMapping("/api/barang")
    @ResponseBody
    public ResponseEntity<?> apiCreateBarang(@RequestBody Map<String, Object> payload, HttpSession session) {
        Pengguna sessionUser = (Pengguna) session.getAttribute("userLogin");
        if (sessionUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Silakan login terlebih dahulu"));
        }
        Pengguna penjual = penggunaRepo.findById(sessionUser.getIdPengguna()).orElseThrow();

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

    @PutMapping("/api/barang/{idBarang}")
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

    @DeleteMapping("/api/barang/{idBarang}")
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

    @PostMapping("/api/barang/{idBarang}/boost")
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
        user.setSaldo(user.getSaldo().subtract(fee));
        Pengguna updatedUser = penggunaRepo.save(user);
        session.setAttribute("userLogin", updatedUser);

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

    private Map<String, Object> toOrderDto(Transaksi t) {
        Barang b = t.getBarang();
        Pengguna pembeli = t.getPembeli();
        Pengguna penjual = b.getPenjual();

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

        String statusDana = pembayaranRepo.findByTransaksi(t)
                .map(Pembayaran::getStatusDana)
                .orElse("Ditahan");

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

    private void kreditSaldoPenjualJikaBelum(Transaksi trx) {
        Optional<Pembayaran> bayarOpt = pembayaranRepo.findByTransaksi(trx);
        Pembayaran bayar = bayarOpt.orElseGet(() -> {
            Pembayaran baru = new Pembayaran();
            baru.setTransaksi(trx);
            baru.setMetodePembayaran("QRIS");
            baru.setNominal(trx.getTotalHarga() != null ? trx.getTotalHarga() : trx.getBarang().getHarga());
            baru.setStatusPembayaran("Berhasil");
            baru.setStatusDana("Ditahan");
            return pembayaranRepo.save(baru);
        });

        if (!"Diteruskan".equalsIgnoreCase(bayar.getStatusDana())) {
            bayar.setStatusPembayaran("Berhasil");
            bayar.setStatusDana("Diteruskan");
            if (bayar.getWaktuBayar() == null) {
                bayar.setWaktuBayar(LocalDateTime.now());
            }
            pembayaranRepo.save(bayar);

            Pengguna penjual = penggunaRepo.findById(trx.getBarang().getPenjual().getIdPengguna()).orElseThrow();
            BigDecimal hargaBarang = trx.getBarang().getHarga() != null ? trx.getBarang().getHarga() : BigDecimal.ZERO;
            penjual.setSaldo(penjual.getSaldo().add(hargaBarang));
            penggunaRepo.save(penjual);
        }
    }

    @GetMapping("/api/transaksi")
    @ResponseBody
    @SuppressWarnings("rawtypes")
    public ResponseEntity<List> apiGetAllTransaksi() {
        List result = transaksiRepo.findAll().stream()
                .map(t -> (Map) toOrderDto(t))
                .collect(Collectors.toList());
        return ResponseEntity.ok(result);
    }

    @PostMapping("/api/transaksi")
    @ResponseBody
    public ResponseEntity<?> apiCreateTransaksi(@RequestBody Map<String, Object> payload) {
        try {
            Integer idBarang = Integer.parseInt(payload.get("idBarang").toString());
            String buyerEmail = payload.get("buyerEmail").toString().trim().toLowerCase();
            String metode = payload.get("metode") != null ? payload.get("metode").toString() : "QRIS";

            Barang barang = barangRepo.findById(idBarang)
                    .orElseThrow(() -> new RuntimeException("Barang ID " + idBarang + " tidak ditemukan"));
            Pengguna pembeli = penggunaRepo.findByEmail(buyerEmail)
                    .orElseThrow(() -> new RuntimeException("Pembeli email " + buyerEmail + " tidak ditemukan di database"));

            if ("Dompet LokalShop".equalsIgnoreCase(metode)) {
                BigDecimal total = barang.getHarga().add(new BigDecimal("2000"));
                if (pembeli.getSaldo() == null || pembeli.getSaldo().compareTo(total) < 0) {
                    return ResponseEntity.badRequest().body(Map.of("message", "Saldo Dompet LokalShop tidak mencukupi."));
                }
                pembeli.setSaldo(pembeli.getSaldo().subtract(total));
                penggunaRepo.save(pembeli);
            }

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

            Pembayaran bayar = new Pembayaran();
            bayar.setTransaksi(savedTrx);
            bayar.setMetodePembayaran(metode);
            bayar.setNominal(totalBayar);
            bayar.setStatusPembayaran("Berhasil");
            bayar.setStatusDana("Ditahan");
            bayar.setWaktuBayar(LocalDateTime.now());
            pembayaranRepo.save(bayar);

            barang.setStatusListing("Terjual");
            barangRepo.save(barang);

            return ResponseEntity.ok(toOrderDto(savedTrx));
        } catch (Exception e) {
            e.printStackTrace();
            Throwable root = e;
            while (root.getCause() != null) root = root.getCause();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Error server: " + root.getMessage()));
        }
    }

    @PutMapping("/api/transaksi/{idTransaksi}/status")
 @ResponseBody
 public ResponseEntity<?> apiUpdateStatusTransaksi(
         @PathVariable Integer idTransaksi,
         @RequestBody Map<String, Object> payload) {
     try {
         Transaksi trx = transaksiRepo.findById(idTransaksi)
                 .orElseThrow(() -> new RuntimeException("Transaksi tidak ditemukan"));
         String status = payload.get("status").toString();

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

         if (payload.get("alasanBatal") != null) {
             trx.setAlasanBatal(payload.get("alasanBatal").toString());
         }
         if (payload.get("date") != null && payload.get("time") != null) {
             trx.setWaktuPertemuan(LocalDateTime.parse(payload.get("date") + "T" + payload.get("time") + ":00"));
         }

         if ("Menunggu Konfirmasi Pembeli".equalsIgnoreCase(status)) {
             trx.setWktKonfirmPenjual(LocalDateTime.now());
         } else if ("Selesai".equalsIgnoreCase(status)) {
             trx.setWktKonfirmPembeli(LocalDateTime.now());
             kreditSaldoPenjualJikaBelum(trx);
         } else if ("Ditolak".equalsIgnoreCase(status) || "Batal".equalsIgnoreCase(status)) {
             Barang b = trx.getBarang();
             b.setStatusListing("Tersedia");
             barangRepo.save(b);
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

    @GetMapping("/api/pengguna/by-email")
    @ResponseBody
    public ResponseEntity<?> apiGetPenggunaByEmail(@RequestParam String email) {
        Optional<Pengguna> opt = penggunaRepo.findByEmail(email.trim().toLowerCase());
        if (opt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Pengguna tidak ditemukan"));
        }
        return ResponseEntity.ok(Map.of("user", toUserDto(opt.get())));
    }
}