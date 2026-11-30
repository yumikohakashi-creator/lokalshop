package com.example.lokalshop.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity // [ORM/PBO] Memetakan class Java ini menjadi tabel 'barang' di database PostgreSQL
@Table(name = "barang")
public class Barang {
    @Id // [IDENTITAS OBJEK] Primary Key unik untuk membedakan tiap instans objek Barang
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_barang")
    private Integer idBarang; // [ENCAPSULATION] Atribut dibuat private agar tidak diubah sembarangan dari luar class

    @ManyToOne // [RELASI OBJEK / ASSOCIATION] Banyak objek Barang dimiliki oleh satu objek Pengguna
    @JoinColumn(name = "id_penjual", nullable = false)
    private Pengguna penjual; // [COMPOSITION] Menyimpan referensi objek Pengguna langsung, bukan sekadar integer ID

    @Column(name = "nama_barang")
    private String namaBarang; // [ENCAPSULATION] Information hiding

    private String deskripsi;
    private BigDecimal harga; // Menggunakan objek BigDecimal agar perhitungan uang presisi

    @Column(name = "kondisi_barang")
    private String kondisiBarang;

    @Column(name = "foto_barang")
    private String fotoBarang;

    @Column(name = "status_listing")
    private String statusListing = "Tersedia"; // [DEFAULT STATE] Nilai awal atribut saat objek Barang baru diinstansiasi

    @Transient // [NON-PERSISTENT STATE] Atribut khusus objek di memori Java untuk UI, tidak dibuatkan kolom di database
    private boolean isBoosted = false;

    // [ENCAPSULATION - GETTER & SETTER] Akses terkontrol untuk membaca & mengubah atribut private
    public Integer getIdBarang() { return idBarang; }
    public void setIdBarang(Integer idBarang) { this.idBarang = idBarang; }
    public Pengguna getPenjual() { return penjual; }
    public void setPenjual(Pengguna penjual) { this.penjual = penjual; }
    public String getNamaBarang() { return namaBarang; }
    public void setNamaBarang(String namaBarang) { this.namaBarang = namaBarang; }
    public String getDeskripsi() { return deskripsi; }
    public void setDeskripsi(String deskripsi) { this.deskripsi = deskripsi; }
    public BigDecimal getHarga() { return harga; }
    public void setHarga(BigDecimal harga) { this.harga = harga; }
    public String getKondisiBarang() { return kondisiBarang; }
    public void setKondisiBarang(String kondisiBarang) { this.kondisiBarang = kondisiBarang; }
    public String getFotoBarang() { return fotoBarang; }
    public void setFotoBarang(String fotoBarang) { this.fotoBarang = fotoBarang; }
    public String getStatusListing() { return statusListing; }
    public void setStatusListing(String statusListing) { this.statusListing = statusListing; }
    public boolean getIsBoosted() { return isBoosted; }
    public void setIsBoosted(boolean isBoosted) { this.isBoosted = isBoosted; }
}