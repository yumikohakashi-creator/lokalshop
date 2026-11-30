package com.example.lokalshop.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity // [ORM] Entitas untuk sistem escrow penahanan dana sementara sebelum COD selesai
@Table(name = "pembayaran")
public class Pembayaran {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pembayaran")
    private Integer idPembayaran;

    @OneToOne // [RELASI 1-KE-1 / COMPOSITION] Satu objek Pembayaran terikat eksklusif pada satu objek Transaksi
    @JoinColumn(name = "id_transaksi", nullable = false, unique = true)
    private Transaksi transaksi;

    @Column(name = "metode_pembayaran")
    private String metodePembayaran;

    @Column(name = "nominal")
    private BigDecimal nominal;

    @Column(name = "status_pembayaran")
    private String statusPembayaran;

    @Column(name = "status_dana")
    private String statusDana; // [ESCROW STATE] Ditahan -> Diteruskan atau Dikembalikan

    @Column(name = "waktu_bayar")
    private LocalDateTime waktuBayar;

    // [ENCAPSULATION - GETTER & SETTER] Melindungi integritas data keuangan
    public Integer getIdPembayaran() { return idPembayaran; }
    public void setIdPembayaran(Integer idPembayaran) { this.idPembayaran = idPembayaran; }
    public Transaksi getTransaksi() { return transaksi; }
    public void setTransaksi(Transaksi transaksi) { this.transaksi = transaksi; }
    public String getMetodePembayaran() { return metodePembayaran; }
    public void setMetodePembayaran(String metodePembayaran) { this.metodePembayaran = metodePembayaran; }
    public BigDecimal getNominal() { return nominal; }
    public void setNominal(BigDecimal nominal) { this.nominal = nominal; }
    public String getStatusPembayaran() { return statusPembayaran; }
    public void setStatusPembayaran(String statusPembayaran) { this.statusPembayaran = statusPembayaran; }
    public String getStatusDana() { return statusDana; }
    public void setStatusDana(String statusDana) { this.statusDana = statusDana; }
    public LocalDateTime getWaktuBayar() { return waktuBayar; }
    public void setWaktuBayar(LocalDateTime waktuBayar) { this.waktuBayar = waktuBayar; }
}