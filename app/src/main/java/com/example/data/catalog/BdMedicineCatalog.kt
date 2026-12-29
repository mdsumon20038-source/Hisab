package com.example.data.catalog

import com.example.data.local.MedicineEntity

/**
 * Reference starter catalog of commonly stocked everyday medicines in Bangladesh pharmacies.
 * Imported strictly as catalog templates (zero stock, zero transactions). Owners set their real
 * batch prices, quantities, and expiry dates when recording purchases.
 */
data class StarterMedicineTemplate(
    val name: String,
    val genericName: String,
    val company: String,
    val strength: String,
    val dosageForm: String,
    val category: String,
    val unitsPerStrip: Int,
    val stripsPerBox: Int,
    val defaultSellingPrice: Double,
    val suggestedRack: String,
    val minStockQty: Int = 20,
) {
    fun key(): String = "${name.lowercase()}|${strength.lowercase()}|${dosageForm.lowercase()}"

    fun toEntity(): MedicineEntity = MedicineEntity(
        id = "",
        name = name,
        genericName = genericName,
        company = company,
        strength = strength,
        dosageForm = dosageForm,
        category = category,
        unit = if (dosageForm in listOf("Syrup", "Suspension", "Drop", "Ointment", "Inhaler", "Injection", "Saline")) "Bottle/Pc" else "Piece",
        unitsPerStrip = unitsPerStrip,
        stripsPerBox = stripsPerBox,
        rackLocation = suggestedRack,
        defaultPurchasePrice = 0.0,
        defaultSellingPrice = defaultSellingPrice,
        minStockQty = minStockQty,
        active = true,
    )
}

object BdMedicineCatalog {
    val commonMedicines: List<StarterMedicineTemplate> = listOf(
        // Fever & Pain
        StarterMedicineTemplate("Napa", "Paracetamol", "Beximco", "500mg", "Tablet", "Fever & Pain", 10, 50, 1.2, "A-1", 100),
        StarterMedicineTemplate("Napa Extra", "Paracetamol + Caffeine", "Beximco", "500mg+65mg", "Tablet", "Fever & Pain", 10, 20, 2.5, "A-1", 50),
        StarterMedicineTemplate("Napa Extend", "Paracetamol ER", "Beximco", "665mg", "Tablet", "Fever & Pain", 10, 10, 2.0, "A-1", 40),
        StarterMedicineTemplate("Napa", "Paracetamol", "Beximco", "120mg/5ml", "Syrup", "Fever & Pain", 1, 1, 35.0, "S-1", 10),
        StarterMedicineTemplate("Ace", "Paracetamol", "Square", "500mg", "Tablet", "Fever & Pain", 10, 50, 1.2, "A-1", 100),
        StarterMedicineTemplate("Ace Plus", "Paracetamol + Caffeine", "Square", "500mg+65mg", "Tablet", "Fever & Pain", 10, 20, 2.5, "A-1", 50),
        StarterMedicineTemplate("Fast", "Paracetamol", "Acme", "500mg", "Tablet", "Fever & Pain", 10, 30, 1.2, "A-1", 50),
        StarterMedicineTemplate("Rolac", "Ketorolac", "Renata", "10mg", "Tablet", "Pain", 10, 6, 12.0, "A-2", 20),
        StarterMedicineTemplate("Tufnil", "Tolfenamic Acid", "Eskayef", "200mg", "Tablet", "Migraine", 10, 5, 10.0, "A-2", 20),
        StarterMedicineTemplate("Clofenac", "Diclofenac Sodium", "Square", "50mg", "Tablet", "Pain", 10, 10, 2.5, "A-2", 30),

        // Gastric & Ulcer
        StarterMedicineTemplate("Seclo", "Omeprazole", "Square", "20mg", "Capsule", "Gastric", 10, 12, 6.0, "B-1", 60),
        StarterMedicineTemplate("Seclo", "Omeprazole", "Square", "40mg", "Capsule", "Gastric", 10, 6, 10.0, "B-1", 30),
        StarterMedicineTemplate("Sergel", "Esomeprazole", "Healthcare", "20mg", "Capsule", "Gastric", 10, 15, 7.0, "B-1", 60),
        StarterMedicineTemplate("Sergel", "Esomeprazole", "Healthcare", "40mg", "Capsule", "Gastric", 10, 6, 10.0, "B-1", 30),
        StarterMedicineTemplate("Maxpro", "Esomeprazole", "Renata", "20mg", "Tablet", "Gastric", 14, 10, 7.0, "B-1", 50),
        StarterMedicineTemplate("Pantonix", "Pantoprazole", "Incepta", "20mg", "Tablet", "Gastric", 14, 6, 7.0, "B-1", 40),
        StarterMedicineTemplate("Finix", "Rabeprazole", "Opsonin", "20mg", "Tablet", "Gastric", 10, 10, 7.0, "B-1", 40),
        StarterMedicineTemplate("Antacid Plus", "Al-Mg Hydroxide + Simethicone", "Square", "200ml", "Suspension", "Gastric", 1, 1, 90.0, "S-2", 10),
        StarterMedicineTemplate("Gaviscon", "Sodium Alginate", "Reckitt", "200ml", "Suspension", "Gastric", 1, 1, 185.0, "S-2", 6),
        StarterMedicineTemplate("Omidon", "Domperidone", "Incepta", "10mg", "Tablet", "Nausea", 10, 10, 3.5, "B-2", 50),
        StarterMedicineTemplate("Algin", "Tiemonium Methylsulphate", "Renata", "50mg", "Tablet", "Stomach Pain", 10, 10, 6.0, "B-2", 40),
        StarterMedicineTemplate("Viset", "Tiemonium Methylsulphate", "Healthcare", "50mg", "Tablet", "Stomach Pain", 10, 10, 6.0, "B-2", 30),

        // Allergy & Respiratory
        StarterMedicineTemplate("Fexo", "Fexofenadine", "Square", "120mg", "Tablet", "Allergy", 10, 5, 9.0, "C-1", 40),
        StarterMedicineTemplate("Alatrol", "Cetirizine", "Square", "10mg", "Tablet", "Allergy", 10, 10, 3.0, "C-1", 50),
        StarterMedicineTemplate("Histacin", "Chlorpheniramine", "Opsonin", "4mg", "Tablet", "Allergy", 10, 20, 0.5, "C-1", 50),
        StarterMedicineTemplate("Monas", "Montelukast", "Acme", "10mg", "Tablet", "Asthma", 10, 3, 17.5, "C-2", 30),
        StarterMedicineTemplate("Montair", "Montelukast", "Incepta", "10mg", "Tablet", "Asthma", 10, 3, 17.5, "C-2", 30),
        StarterMedicineTemplate("Tuska", "Dextromethorphan + Pseudo", "Square", "100ml", "Syrup", "Cough", 1, 1, 130.0, "S-3", 8),
        StarterMedicineTemplate("Adryl", "Diphenhydramine", "Square", "100ml", "Syrup", "Cough", 1, 1, 80.0, "S-3", 8),
        StarterMedicineTemplate("Azmasol", "Salbutamol", "Beximco", "100mcg", "Inhaler", "Asthma", 1, 1, 250.0, "C-2", 5),

        // Antibiotics
        StarterMedicineTemplate("Amodis", "Metronidazole", "Square", "400mg", "Tablet", "Antibiotic", 10, 10, 1.7, "D-1", 60),
        StarterMedicineTemplate("Filmet", "Metronidazole", "Sanofi", "400mg", "Tablet", "Antibiotic", 10, 10, 1.7, "D-1", 50),
        StarterMedicineTemplate("Zimax", "Azithromycin", "Square", "500mg", "Tablet", "Antibiotic", 6, 3, 35.0, "D-1", 18),
        StarterMedicineTemplate("Azithrocin", "Azithromycin", "Beximco", "500mg", "Tablet", "Antibiotic", 6, 3, 35.0, "D-1", 18),
        StarterMedicineTemplate("Cef-3", "Cefixime", "Square", "200mg", "Capsule", "Antibiotic", 6, 2, 35.0, "D-2", 18),
        StarterMedicineTemplate("Denvar", "Cefixime", "Drug Int.", "200mg", "Capsule", "Antibiotic", 6, 2, 35.0, "D-2", 18),
        StarterMedicineTemplate("Moxacil", "Amoxicillin", "Square", "500mg", "Capsule", "Antibiotic", 10, 10, 7.0, "D-2", 30),
        StarterMedicineTemplate("Ciprocin", "Ciprofloxacin", "Square", "500mg", "Tablet", "Antibiotic", 10, 5, 15.0, "D-2", 30),

        // Diabetes & Blood Pressure
        StarterMedicineTemplate("Comet", "Metformin", "Square", "500mg", "Tablet", "Diabetes", 10, 10, 4.0, "E-1", 50),
        StarterMedicineTemplate("Comet", "Metformin", "Square", "850mg", "Tablet", "Diabetes", 10, 6, 6.0, "E-1", 30),
        StarterMedicineTemplate("Secrin", "Glimepiride", "Square", "2mg", "Tablet", "Diabetes", 10, 3, 10.0, "E-1", 30),
        StarterMedicineTemplate("Bizoran", "Amlodipine + Olmesartan", "Beximco", "5/20mg", "Tablet", "BP & Heart", 10, 3, 16.0, "E-2", 30),
        StarterMedicineTemplate("Amdocal", "Amlodipine", "Beximco", "5mg", "Tablet", "BP & Heart", 10, 5, 5.0, "E-2", 30),
        StarterMedicineTemplate("Angilock", "Losartan Potassium", "Square", "50mg", "Tablet", "BP & Heart", 10, 3, 8.0, "E-2", 30),
        StarterMedicineTemplate("Rostab", "Rosuvastatin", "Incepta", "10mg", "Tablet", "Cholesterol", 10, 3, 15.0, "E-2", 30),

        // Vitamins & Minerals
        StarterMedicineTemplate("Coralcal-D", "Calcium + Vitamin D3", "Radiant", "500mg", "Tablet", "Vitamin", 15, 2, 12.0, "F-1", 30),
        StarterMedicineTemplate("Bextram Gold", "Multivitamin", "Beximco", "A-Z", "Tablet", "Vitamin", 15, 2, 10.0, "F-1", 30),
        StarterMedicineTemplate("Neuro-B", "Vitamin B1+B6+B12", "Square", "100/200/200", "Tablet", "Vitamin", 10, 3, 10.0, "F-1", 30),
        StarterMedicineTemplate("Ceevit", "Vitamin C", "Square", "250mg", "Tablet", "Vitamin", 10, 20, 1.9, "F-1", 50),
        StarterMedicineTemplate("Xinc", "Zinc Sulphate", "Eskayef", "20mg", "Tablet", "Vitamin", 10, 10, 3.0, "F-1", 40),

        // ORS, Eye/Nasal Drops & Topicals
        StarterMedicineTemplate("Orsaline-N", "ORS", "SMC", "10.25g", "Saline", "ORS", 1, 25, 6.0, "G-1", 50),
        StarterMedicineTemplate("Antazol", "Xylometazoline", "Square", "0.1%", "Drop", "Nasal Drop", 1, 1, 25.0, "G-2", 10),
        StarterMedicineTemplate("Burna", "Silver Sulfadiazine", "Beximco", "25g", "Ointment", "Topical", 1, 1, 90.0, "G-2", 6),
        StarterMedicineTemplate("Povisep", "Povidone Iodine", "Jayson", "100ml", "Ointment", "Antiseptic", 1, 1, 120.0, "G-2", 6),
    )
}
