package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "organizations")
data class OrganizationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val orgType: String, // "جامعة / معهد", "شركة / مؤسسة", "منشأة صحية", "قطاع حكومي"
    val adminEmail: String,
    val joinCode: String, // e.g. "PT-8X49"
    val logoResName: String = "img_org_hero_1785517516898",
    val status: String = "نشط", // "نشط", "قيد المراجعة", "معلق"
    val mrrAmountYer: Long = 250000,
    val totalEmployees: Int = 120,
    val activeBranches: Int = 2,
    val createdAt: String = "2026-10-01"
)

@Entity(tableName = "branches")
data class BranchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orgId: Long,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = 300,
    val isActive: Boolean = true
)

@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orgId: Long,
    val branchId: Long,
    val employeeCode: String,
    val fullName: String,
    val email: String,
    val role: String = "موظف", // "مدير النظام", "مشرف فرع", "موظف"
    val status: String = "معتمد", // "معتمد", "قيد الانتظار"
    val registeredDevice: String = "Samsung Galaxy S24 Ultra",
    val avatarInitial: String = "م"
)

@Entity(tableName = "attendance_records")
data class AttendanceRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val employeeId: Long,
    val employeeName: String,
    val employeeCode: String,
    val orgName: String,
    val branchName: String,
    val checkInTime: String,
    val checkOutTime: String = "--:--",
    val date: String,
    val status: String, // "حضور منتظم", "تأخير", "خارج النطاق", "مهمة خارجية"
    val geofenceStatus: String, // "داخل النطاق (45m)", "انتهاك جغرافي (850m)"
    val verificationMethod: String = "بصمة الأصبع البيومترية",
    val distanceMeters: Int = 45,
    val deviceModel: String = "Samsung Galaxy S24 Ultra"
)

@Entity(tableName = "payment_gateways")
data class PaymentGatewayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gatewayName: String, // "تطبيق جيب - Jeeb", "تحويل بالبطاقة الشخصية", "تحويل برقم الهاتف"
    val providerCode: String, // "JEEB_WALLET", "KURAIMI_ID", "MOBILE_MONEY"
    val description: String,
    val isEnabled: Boolean = true,
    val totalVolumeYer: Long = 4200000,
    val transactionCount: Int = 148,
    val iconName: String = "account_balance_wallet"
)

@Entity(tableName = "transactions")
data class TransactionRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orgName: String,
    val amountYer: Long,
    val paymentMethod: String,
    val timestamp: String,
    val status: String = "مكتمل" // "مكتمل", "قيد المعالجة", "مرفوض"
)
