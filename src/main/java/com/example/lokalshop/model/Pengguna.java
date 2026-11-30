package com.example.lokalshop.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity // [ORM] Representasi tabel 'pengguna' dalam bentuk class Java
@Table(name = "pengguna")
public class Pengguna {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pengguna")
    private Integer idPengguna; // [ENCAPSULATION] Atribut private hanya bisa diakses lewat getter/setter

    private String nama;
    private String email;
    private String password;

    @Column(name = "nomor_telepon")
    private String nomorTelepon;

    @Column(name = "koordinat_lokasi")
    private String koordinatLokasi;

    @Column(name = "saldo")
    private BigDecimal saldo = BigDecimal.ZERO; // [INISIALISASI STATE] Setiap objek Pengguna baru otomatis bersaldo 0

    // [ENCAPSULATION - GETTER & SETTER] Jembatan akses data antar-objek
    public Integer getIdPengguna() { return idPengguna; }
    public void setIdPengguna(Integer idPengguna) { this.idPengguna = idPengguna; }
    public String getNama() { return nama; }
    public void setNama(String nama) { this.nama = nama; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getNomorTelepon() { return nomorTelepon; }
    public void setNomorTelepon(String nomorTelepon) { this.nomorTelepon = nomorTelepon; }
    public String getKoordinatLokasi() { return koordinatLokasi; }
    public void setKoordinatLokasi(String koordinatLokasi) { this.koordinatLokasi = koordinatLokasi; }

    // [DEFENSIVE GETTER / ENCAPSULATION] Menjamin saldo tidak pernah mengembalikan null
    public BigDecimal getSaldo() { return saldo != null ? saldo : BigDecimal.ZERO; }
    public void setSaldo(BigDecimal saldo) { this.saldo = saldo; }
}