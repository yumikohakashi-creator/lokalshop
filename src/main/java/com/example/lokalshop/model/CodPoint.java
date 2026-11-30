package com.example.lokalshop.model;

import jakarta.persistence.*;

@Entity // [ORM] Memetakan titik lokasi Safe COD menjadi objek Java
@Table(name = "cod_point")
public class CodPoint {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_cod")
    private Integer idCod; // [ENCAPSULATION] Identitas unik titik temu COD

    @Column(name = "nama_titik")
    private String namaTitik; // [ENCAPSULATION] Nama lokasi temu

    private String alamat;

    @Column(name = "koordinat_lokasi")
    private String koordinatLokasi; // Menyimpan string latitude & longitude untuk hitung jarak Haversine

    // [GETTER & SETTER] Menyediakan akses baca-tulis yang aman untuk Controller
    public Integer getIdCod() { return idCod; }
    public void setIdCod(Integer idCod) { this.idCod = idCod; }
    public String getNamaTitik() { return namaTitik; }
    public void setNamaTitik(String namaTitik) { this.namaTitik = namaTitik; }
    public String getAlamat() { return alamat; }
    public void setAlamat(String alamat) { this.alamat = alamat; }
    public String getKoordinatLokasi() { return koordinatLokasi; }
    public void setKoordinatLokasi(String koordinatLokasi) { this.koordinatLokasi = koordinatLokasi; }
}