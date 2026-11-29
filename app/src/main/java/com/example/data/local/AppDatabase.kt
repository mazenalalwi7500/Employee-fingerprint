package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        OrganizationEntity::class,
        BranchEntity::class,
        EmployeeEntity::class,
        AttendanceRecordEntity::class,
        PaymentGatewayEntity::class,
        TransactionRecordEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun organizationDao(): OrganizationDao
    abstract fun branchDao(): BranchDao
    abstract fun employeeDao(): EmployeeDao
    abstract fun attendanceDao(): AttendanceDao
    abstract fun paymentGatewayDao(): PaymentGatewayDao
    abstract fun transactionDao(): TransactionDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "prism_trust_db"
                )
                .addCallback(DatabaseCallback())
                .build()
                INSTANCE = instance
                instance
            }
        }

        private class DatabaseCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        populateInitialData(database)
                    }
                }
            }

            suspend fun populateInitialData(db: AppDatabase) {
                // Organizations
                val org1Id = db.organizationDao().insertOrganization(
                    OrganizationEntity(
                        name = "جامعة سبأ الأهلية",
                        orgType = "جامعة / معهد",
                        adminEmail = "admin@saba.edu.ye",
                        joinCode = "PT-SABA88",
                        status = "نشط",
                        mrrAmountYer = 450000,
                        totalEmployees = 340,
                        activeBranches = 3,
                        createdAt = "2026-01-15"
                    )
                )

                val org2Id = db.organizationDao().insertOrganization(
                    OrganizationEntity(
                        name = "شركة أرامكو للخدمات النفطية",
                        orgType = "شركة / مؤسسة",
                        adminEmail = "hr@aramco.com",
                        joinCode = "PT-8X49",
                        status = "نشط",
                        mrrAmountYer = 1200000,
                        totalEmployees = 850,
                        activeBranches = 5,
                        createdAt = "2026-03-20"
                    )
                )

                db.organizationDao().insertOrganization(
                    OrganizationEntity(
                        name = "مستشفى الثورة النموذجي العام",
                        orgType = "منشأة صحية",
                        adminEmail = "info@al-thawra-hospital.org",
                        joinCode = "PT-THAWRA1",
                        status = "قيد المراجعة",
                        mrrAmountYer = 350000,
                        totalEmployees = 210,
                        activeBranches = 2,
                        createdAt = "2026-08-10"
                    )
                )

                // Branches
                db.branchDao().insertBranch(
                    BranchEntity(
                        orgId = org1Id,
                        name = "المقر الرئيسي - أمانة العاصمة",
                        address = "شارع الخمسين، صنعاء",
                        latitude = 15.3694,
                        longitude = 44.1910,
                        radiusMeters = 250,
                        isActive = true
                    )
                )
                db.branchDao().insertBranch(
                    BranchEntity(
                        orgId = org2Id,
                        name = "مجمع الفروع - عدن",
                        address = "شارع التسعين، المنصورة، عدن",
                        latitude = 12.8258,
                        longitude = 45.0308,
                        radiusMeters = 400,
                        isActive = true
                    )
                )

                // Employees
                // 1. كادر جامعة سبأ (مطابق للوحة تحكم المؤسسة في الصور المرفقة)
                db.employeeDao().insertEmployee(
                    EmployeeEntity(
                        orgId = org1Id,
                        branchId = 1,
                        employeeCode = "EMP-100",
                        fullName = "محمد باسم محمد سعد",
                        email = "m.basem@saba.edu.ye",
                        role = "كلية الحاسوب • أستاذ برمجة",
                        status = "معتمد",
                        registeredDevice = "Samsung SM-S711B",
                        avatarInitial = "م"
                    )
                )
                db.employeeDao().insertEmployee(
                    EmployeeEntity(
                        orgId = org1Id,
                        branchId = 1,
                        employeeCode = "MPM-101",
                        fullName = "مازن جمال محمد راشد",
                        email = "m.jamal@saba.edu.ye",
                        role = "أستاذ • أخصائي برمجة html,css",
                        status = "معتمد",
                        registeredDevice = "Xiaomi M2004J19C",
                        avatarInitial = "م"
                    )
                )

                // 2. كادر شركة أرامكو للخدمات النفطية
                val emp1Id = db.employeeDao().insertEmployee(
                    EmployeeEntity(
                        orgId = org2Id,
                        branchId = 2,
                        employeeCode = "EMP-9021",
                        fullName = "م. مهند محمد العريقي",
                        email = "m.alareqi@aramco.com",
                        role = "مهندس نظم معتمد",
                        status = "معتمد",
                        registeredDevice = "Samsung Galaxy S24 Ultra",
                        avatarInitial = "م"
                    )
                )
                db.employeeDao().insertEmployee(
                    EmployeeEntity(
                        orgId = org2Id,
                        branchId = 2,
                        employeeCode = "EMP-9022",
                        fullName = "د. سارة خالد الحضرمي",
                        email = "s.hadhrami@aramco.com",
                        role = "مشرفة قسم الجودة",
                        status = "معتمد",
                        registeredDevice = "iPhone 15 Pro Max",
                        avatarInitial = "س"
                    )
                )

                // Attendance Records
                db.attendanceDao().insertAttendanceRecord(
                    AttendanceRecordEntity(
                        employeeId = emp1Id,
                        employeeName = "م. مهند محمد العريقي",
                        employeeCode = "EMP-9021",
                        orgName = "شركة أرامكو للخدمات النفطية",
                        branchName = "مجمع الفروع - عدن",
                        checkInTime = "07:58 ص",
                        checkOutTime = "04:15 م",
                        date = "اليوم - 31 أكتوبر 2026",
                        status = "حضور منتظم",
                        geofenceStatus = "داخل النطاق (32m)",
                        verificationMethod = "بصمة الأصبع البيومترية",
                        distanceMeters = 32
                    )
                )

                db.attendanceDao().insertAttendanceRecord(
                    AttendanceRecordEntity(
                        employeeId = emp1Id,
                        employeeName = "م. مهند محمد العريقي",
                        employeeCode = "EMP-9021",
                        orgName = "شركة أرامكو للخدمات النفطية",
                        branchName = "مجمع الفروع - عدن",
                        checkInTime = "08:02 ص",
                        checkOutTime = "04:00 م",
                        date = "أمس - 30 أكتوبر 2026",
                        status = "حضور منتظم",
                        geofenceStatus = "داخل النطاق (48m)",
                        verificationMethod = "بصمة الأصبع البيومترية",
                        distanceMeters = 48
                    )
                )

                db.attendanceDao().insertAttendanceRecord(
                    AttendanceRecordEntity(
                        employeeId = 2,
                        employeeName = "د. سارة خالد الحضرمي",
                        employeeCode = "EMP-9022",
                        orgName = "شركة أرامكو للخدمات النفطية",
                        branchName = "مجمع الفروع - عدن",
                        checkInTime = "08:24 ص",
                        checkOutTime = "--:--",
                        date = "اليوم - 31 أكتوبر 2026",
                        status = "تأخير",
                        geofenceStatus = "داخل النطاق (110m)",
                        verificationMethod = "بصمة الوجه الثلاثية",
                        distanceMeters = 110
                    )
                )

                // Payment Gateways
                db.paymentGatewayDao().insertGateway(
                    PaymentGatewayEntity(
                        gatewayName = "تطبيق جيب - Jeeb Wallet",
                        providerCode = "JEEB_WALLET",
                        description = "بوابة الدفع الفوري عبر محفظة جيب الإلكترونية السريعة",
                        isEnabled = true,
                        totalVolumeYer = 2850000,
                        transactionCount = 94,
                        iconName = "account_balance_wallet"
                    )
                )

                db.paymentGatewayDao().insertGateway(
                    PaymentGatewayEntity(
                        gatewayName = "تحويل بالبطاقة الشخصية (الكريمي / النجم / الإمتياز)",
                        providerCode = "KURAIMI_ID",
                        description = "إمكانية إيداع الاشتراكات عبر حاسب الكريمي المميز ببطاقة الهوية الوطنية",
                        isEnabled = true,
                        totalVolumeYer = 1250000,
                        transactionCount = 42,
                        iconName = "credit_card"
                    )
                )

                db.paymentGatewayDao().insertGateway(
                    PaymentGatewayEntity(
                        gatewayName = "تحويل برقم الهاتف (موبايل موني / جوالي / فلوسك)",
                        providerCode = "MOBILE_MONEY",
                        description = "ربط وتأكيد الدفع التلقائي برقم المحفظة الإلكترونية على الهاتف",
                        isEnabled = true,
                        totalVolumeYer = 680000,
                        transactionCount = 28,
                        iconName = "phone_android"
                    )
                )

                // Transactions
                db.transactionDao().insertTransaction(
                    TransactionRecordEntity(
                        orgName = "شركة أرامكو للخدمات النفطية",
                        amountYer = 1200000,
                        paymentMethod = "تطبيق جيب - Jeeb Wallet",
                        timestamp = "31 أكتوبر 2026 - 09:30 ص",
                        status = "مكتمل"
                    )
                )

                db.transactionDao().insertTransaction(
                    TransactionRecordEntity(
                        orgName = "جامعة سبأ الأهلية",
                        amountYer = 450000,
                        paymentMethod = "تحويل الكريمي (حساب 289124)",
                        timestamp = "30 أكتوبر 2026 - 02:15 م",
                        status = "مكتمل"
                    )
                )
            }
        }
    }
}
