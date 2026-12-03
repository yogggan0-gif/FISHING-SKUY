package com.example.data

import android.content.Context
import com.example.R
import com.example.engine.TextFilter
import com.example.model.CaughtFish
import com.example.model.ChatMessageItem
import com.example.model.FishMutation
import com.example.model.FishRarity
import com.example.model.FishdexRecord
import com.example.model.FishingLocation
import com.example.model.GlobalCatchAnnouncement
import com.example.model.PlayerSaveData
import com.example.model.RemotePlayerAvatar
import com.example.model.RoomSummary
import com.example.model.WeatherType
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID
import kotlin.random.Random

class FirebaseGameRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google sebelum mengakses cloud.")
    }

    suspend fun loadCloudSave(): Result<PlayerSaveData?> {
        var path = "players/unauthenticated"
        return try {
            val uid = requireUserId()
            path = "players/$uid"
            val doc = db.collection("players").document(uid).get().await()
            if (!doc.exists()) {
                return Result.success(null)
            }
            val bagSnap = db.collection("players").document(uid).collection("bag").get().await()
            val bagList = bagSnap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                CaughtFish(
                    id = d.id,
                    speciesId = (data["speciesId"] as? String) ?: return@mapNotNull null,
                    name = (data["fishName"] as? String) ?: "Ikan",
                    locationId = (data["locationId"] as? String) ?: FishingLocation.SUWUK.id,
                    rarityId = (data["rarity"] as? String) ?: FishRarity.COMMON.id,
                    mutationId = (data["mutation"] as? String) ?: FishMutation.NORMAL.id,
                    weightKg = ((data["weightKg"] as? Number)?.toDouble() ?: 0.5).toFloat(),
                    valueCoins = (data["valueCoins"] as? Number)?.toInt() ?: 10,
                    oddsDenominator = (data["oddsDenominator"] as? Number)?.toInt() ?: 1,
                    caughtAtEpochMs = d.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.toDate()?.time ?: System.currentTimeMillis()
                )
            }

            val dexSnap = db.collection("players").document(uid).collection("fishdex").get().await()
            val dexMap = mutableMapOf<String, FishdexRecord>()
            for (d in dexSnap.documents) {
                val data = d.data ?: continue
                val speciesId = (data["speciesId"] as? String) ?: d.id
                val muts = (data["mutations"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                dexMap[speciesId] = FishdexRecord(
                    speciesId = speciesId,
                    bestWeightKg = ((data["bestWeightKg"] as? Number)?.toDouble() ?: 0.0).toFloat(),
                    catchCount = (data["catchCount"] as? Number)?.toInt() ?: 1,
                    unlockedMutations = muts
                )
            }

            val data = doc.data ?: return Result.success(null)
            val ownedRods = (data["ownedRodIds"] as? List<*>)?.mapNotNull { it as? String }?.ifEmpty {
                listOf("rod_bambu")
            } ?: listOf("rod_bambu")

            val profile = PlayerSaveData(
                displayName = (data["displayName"] as? String) ?: "Pemancing",
                coins = (data["coins"] as? Number)?.toInt() ?: 250,
                equippedRodId = (data["equippedRodId"] as? String) ?: "rod_bambu",
                ownedRodIds = ownedRods,
                currentLocationId = (data["currentLocationId"] as? String) ?: FishingLocation.SUWUK.id,
                inventory = bagList,
                fishdex = dexMap,
                heaviestCatchKg = ((data["heaviestCatchKg"] as? Number)?.toDouble() ?: 0.0).toFloat(),
                heaviestCatchName = (data["heaviestCatchName"] as? String) ?: "",
                totalCatches = (data["totalCatches"] as? Number)?.toInt() ?: 0,
                spinTokens = (data["spinTokens"] as? Number)?.toInt() ?: 2,
                lastSpinEpochMs = (data["lastSpinEpochMs"] as? Number)?.toLong() ?: 0L,
                updatedAtEpochMs = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.time ?: System.currentTimeMillis()
            )
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun upsertPlayerProfile(save: PlayerSaveData): Result<Unit> {
        var path = "players/unauthenticated"
        return try {
            val uid = requireUserId()
            path = "players/$uid"
            val docRef = db.collection("players").document(uid)
            val existing = docRef.get().await()
            val cleanName = TextFilter.sanitizeDisplayName(save.displayName)
            val boundedRods = save.ownedRodIds.distinct().take(20).ifEmpty { listOf("rod_bambu") }

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "coins" to save.coins.coerceAtLeast(0),
                    "equippedRodId" to save.equippedRodId,
                    "ownedRodIds" to boundedRods,
                    "currentLocationId" to save.currentLocationId,
                    "heaviestCatchKg" to save.heaviestCatchKg.toDouble().coerceAtLeast(0.0),
                    "heaviestCatchName" to save.heaviestCatchName.take(60),
                    "totalCatches" to save.totalCatches.coerceAtLeast(0),
                    "spinTokens" to save.spinTokens.coerceAtLeast(0),
                    "lastSpinEpochMs" to save.lastSpinEpochMs.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "coins" to save.coins.coerceAtLeast(0),
                        "equippedRodId" to save.equippedRodId,
                        "ownedRodIds" to boundedRods,
                        "currentLocationId" to save.currentLocationId,
                        "heaviestCatchKg" to save.heaviestCatchKg.toDouble().coerceAtLeast(0.0),
                        "heaviestCatchName" to save.heaviestCatchName.take(60),
                        "totalCatches" to save.totalCatches.coerceAtLeast(0),
                        "spinTokens" to save.spinTokens.coerceAtLeast(0),
                        "lastSpinEpochMs" to save.lastSpinEpochMs.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCaughtFishToCloud(fish: CaughtFish, dexRecord: FishdexRecord): Result<Unit> {
        var path = "players/unauthenticated"
        return try {
            val uid = requireUserId()
            val cleanFishId = fish.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "").ifBlank { "f_${System.currentTimeMillis()}" }
            path = "players/$uid/bag/$cleanFishId"
            val bagRef = db.collection("players").document(uid).collection("bag").document(cleanFishId)
            bagRef.set(
                mapOf(
                    "userId" to uid,
                    "speciesId" to fish.speciesId,
                    "fishName" to TextFilter.sanitizeDisplayName(fish.name).ifBlank { fish.name.take(60) },
                    "locationId" to fish.locationId,
                    "rarity" to fish.rarityId,
                    "mutation" to fish.mutationId,
                    "weightKg" to fish.weightKg.toDouble().coerceAtLeast(0.01),
                    "valueCoins" to fish.valueCoins.coerceAtLeast(0),
                    "oddsDenominator" to fish.oddsDenominator.coerceAtLeast(1),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val dexRef = db.collection("players").document(uid).collection("fishdex").document(dexRecord.speciesId)
            val dexSnap = dexRef.get().await()
            val boundedMuts = dexRecord.unlockedMutations.distinct().take(5)
            if (!dexSnap.exists()) {
                dexRef.set(
                    mapOf(
                        "userId" to uid,
                        "speciesId" to dexRecord.speciesId,
                        "bestWeightKg" to dexRecord.bestWeightKg.toDouble().coerceAtLeast(0.0),
                        "catchCount" to dexRecord.catchCount.coerceAtLeast(1),
                        "mutations" to boundedMuts,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                dexRef.update(
                    mapOf(
                        "bestWeightKg" to dexRecord.bestWeightKg.toDouble().coerceAtLeast(0.0),
                        "catchCount" to dexRecord.catchCount.coerceAtLeast(1),
                        "mutations" to boundedMuts,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun clearCloudBag(fishIds: List<String>): Result<Unit> {
        var path = "players/unauthenticated/bag"
        return try {
            val uid = requireUserId()
            path = "players/$uid/bag"
            val bagCol = db.collection("players").document(uid).collection("bag")
            val docs = bagCol.get().await()
            if (!docs.isEmpty) {
                val batch = db.batch()
                for (d in docs.documents) {
                    batch.delete(d.reference)
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observePublicRooms(): Flow<List<RoomSummary>> = flow {
        requireUserId()
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereEqualTo("visibility", "PUBLIC")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc -> docToRoomSummary(doc) }
                        .filter { it.memberCount in 1..5 }
                }
                .catch { error ->
                    unwrapAndThrowFirestore(error, OperationType.LIST, path)
                }
        )
    }

    fun observeRoom(roomId: String): Flow<RoomSummary?> = flow {
        requireUserId()
        val path = "rooms/$roomId"
        emitAll(
            db.collection("rooms").document(roomId)
                .snapshots()
                .map { doc -> if (doc.exists()) docToRoomSummary(doc) else null }
                .catch { error ->
                    unwrapAndThrowFirestore(error, OperationType.GET, path)
                }
        )
    }

    suspend fun createRoom(
        roomName: String,
        isPublic: Boolean,
        location: FishingLocation,
        weather: WeatherType,
        playerSave: PlayerSaveData
    ): Result<RoomSummary> {
        val code = generateRoomCode()
        val roomId = "room_$code"
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            val cleanRoomName = TextFilter.sanitizeDisplayName(roomName).ifBlank { "Dermaga $code" }
            val vis = if (isPublic) "PUBLIC" else "PRIVATE"
            val roomPayload = mapOf(
                "roomCode" to code,
                "roomName" to cleanRoomName.take(40),
                "hostUid" to uid,
                "visibility" to vis,
                "maxPlayers" to 5,
                "memberUids" to listOf(uid),
                "locationId" to location.id,
                "weather" to weather.id,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("rooms").document(roomId).set(roomPayload).await()

            val summary = RoomSummary(
                roomId = roomId,
                roomCode = code,
                roomName = cleanRoomName,
                hostUid = uid,
                visibility = vis,
                memberCount = 1,
                maxPlayers = 5,
                memberUids = listOf(uid),
                locationId = location.id,
                weatherId = weather.id
            )
            upsertMyAvatarState(summary, playerSave, "IDLE", 0f, 1.65f)
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCode(rawCode: String, playerSave: PlayerSaveData): Result<RoomSummary> {
        val cleanCode = rawCode.uppercase().replace(Regex("[^A-Z0-9]"), "")
        val roomId = if (cleanCode.startsWith("ROOM_")) cleanCode.lowercase() else "room_$cleanCode"
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            require(cleanCode.length in 4..12) { "Kode room tidak valid." }
            val docRef = db.collection("rooms").document(roomId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("Room dengan kode $cleanCode tidak ditemukan."))
            }
            val currentMembers = (snap.get("memberUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            if (uid !in currentMembers) {
                if (currentMembers.size >= 5) {
                    return Result.failure(IllegalStateException("Room sudah penuh (maksimal 5 pemain)."))
                }
                val nextMembers = (currentMembers + uid).distinct()
                docRef.update(
                    mapOf(
                        "memberUids" to nextMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val updatedSnap = docRef.get().await()
            val summary = docToRoomSummary(updatedSnap)
                ?: return Result.failure(IllegalStateException("Gagal membaca data room."))
            upsertMyAvatarState(summary, playerSave, "IDLE", 0f, 1.65f)
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveRoom(roomId: String): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("rooms").document(roomId)
            val snap = roomRef.get().await()
            if (snap.exists()) {
                val members = (snap.get("memberUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                val hostUid = snap.getString("hostUid") ?: ""
                if (hostUid == uid && members.size <= 1) {
                    db.collection("rooms").document(roomId).collection("players").document(uid).delete().await()
                    roomRef.delete().await()
                } else {
                    val remaining = members.filterNot { it == uid }
                    db.collection("rooms").document(roomId).collection("players").document(uid).delete().await()
                    if (remaining.isNotEmpty()) {
                        roomRef.update(
                            mapOf(
                                "memberUids" to remaining,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRoomEnvironment(roomId: String, location: FishingLocation, weather: WeatherType): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            requireUserId()
            db.collection("rooms").document(roomId).update(
                mapOf(
                    "locationId" to location.id,
                    "weather" to weather.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertMyAvatarState(
        room: RoomSummary,
        save: PlayerSaveData,
        fishingState: String,
        posX: Float,
        posZ: Float
    ): Result<Unit> {
        var path = "rooms/${room.roomId}/players/unauthenticated"
        return try {
            val uid = requireUserId()
            path = "rooms/${room.roomId}/players/$uid"
            val members = (room.memberUids + uid).distinct().take(5)
            val docRef = db.collection("rooms").document(room.roomId).collection("players").document(uid)
            val snap = docRef.get().await()
            val payload = mapOf(
                "userId" to uid,
                "displayName" to TextFilter.sanitizeDisplayName(save.displayName),
                "roomMemberUids" to members,
                "posX" to posX.toDouble().coerceIn(-99.0, 99.0),
                "posZ" to posZ.toDouble().coerceIn(-99.0, 99.0),
                "yawDeg" to 180.0,
                "fishingState" to fishingState,
                "rodId" to save.equippedRodId,
                "locationId" to save.currentLocationId,
                "coins" to save.coins.coerceAtLeast(0),
                "heaviestCatchKg" to save.heaviestCatchKg.toDouble().coerceAtLeast(0.0),
                "heaviestCatchName" to save.heaviestCatchName.take(60),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!snap.exists()) {
                docRef.set(payload).await()
            } else {
                docRef.update(
                    payload.filterKeys { it != "userId" }
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeRoomPlayers(roomId: String): Flow<List<RemotePlayerAvatar>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomId/players"
        emitAll(
            db.collection("rooms").document(roomId).collection("players")
                .whereArrayContains("roomMemberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        RemotePlayerAvatar(
                            userId = (data["userId"] as? String) ?: doc.id,
                            displayName = (data["displayName"] as? String) ?: "Pemancing",
                            posX = ((data["posX"] as? Number)?.toDouble() ?: 0.0).toFloat(),
                            posZ = ((data["posZ"] as? Number)?.toDouble() ?: 1.65).toFloat(),
                            yawDeg = ((data["yawDeg"] as? Number)?.toDouble() ?: 180.0).toFloat(),
                            fishingState = (data["fishingState"] as? String) ?: "IDLE",
                            rodId = (data["rodId"] as? String) ?: "rod_bambu",
                            locationId = (data["locationId"] as? String) ?: FishingLocation.SUWUK.id,
                            coins = (data["coins"] as? Number)?.toInt() ?: 0,
                            heaviestCatchKg = ((data["heaviestCatchKg"] as? Number)?.toDouble() ?: 0.0).toFloat(),
                            heaviestCatchName = (data["heaviestCatchName"] as? String) ?: ""
                        )
                    }
                }
                .catch { error ->
                    unwrapAndThrowFirestore(error, OperationType.LIST, path)
                }
        )
    }

    fun observeChatMessages(roomId: String): Flow<List<ChatMessageItem>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomId/messages"
        emitAll(
            db.collection("rooms").document(roomId).collection("messages")
                .whereArrayContains("roomMemberUids", uid)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val ts = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: Timestamp.now()
                        ChatMessageItem(
                            id = doc.id,
                            userId = (data["userId"] as? String) ?: "",
                            senderName = (data["senderName"] as? String) ?: "Pemancing",
                            text = (data["text"] as? String) ?: "",
                            createdAtMs = ts.toDate().time
                        )
                    }.sortedBy { it.createdAtMs }
                }
                .catch { error ->
                    unwrapAndThrowFirestore(error, OperationType.LIST, path)
                }
        )
    }

    suspend fun sendChatMessage(room: RoomSummary, senderName: String, rawText: String): Result<Unit> {
        val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "rooms/${room.roomId}/messages/$msgId"
        return try {
            val uid = requireUserId()
            val clean = TextFilter.sanitizeChatInput(rawText)
            if (clean.isBlank()) {
                return Result.failure(IllegalArgumentException("Pesan tidak boleh kosong atau hanya berisi emoji."))
            }
            val members = (room.memberUids + uid).distinct().take(5)
            db.collection("rooms").document(room.roomId).collection("messages").document(msgId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "senderName" to TextFilter.sanitizeDisplayName(senderName),
                        "text" to clean,
                        "roomMemberUids" to members,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeGlobalAnnouncements(): Flow<List<GlobalCatchAnnouncement>> = flow {
        requireUserId()
        val path = "announcements"
        emitAll(
            db.collection("announcements")
                .whereEqualTo("scope", "GLOBAL")
                .limit(20)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val ts = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: Timestamp(0, 0)
                        val rarity = FishRarity.fromId((data["rarity"] as? String) ?: "LEGENDARY")
                        val mutation = FishMutation.fromId((data["mutation"] as? String) ?: "NORMAL")
                        Triple(
                            ts.toDate().time,
                            GlobalCatchAnnouncement(
                                id = doc.id,
                                playerName = (data["playerName"] as? String) ?: "Pemancing",
                                fishName = (data["fishName"] as? String) ?: "Ikan Langka",
                                rarity = rarity,
                                mutation = mutation,
                                weightKg = ((data["weightKg"] as? Number)?.toDouble() ?: 1.0).toFloat(),
                                oddsDenominator = (data["oddsDenominator"] as? Number)?.toInt() ?: 1000,
                                locationName = (data["locationName"] as? String) ?: "Nusantara"
                            ),
                            Unit
                        )
                    }.sortedByDescending { it.first }.map { it.second }
                }
                .catch { error ->
                    unwrapAndThrowFirestore(error, OperationType.LIST, path)
                }
        )
    }

    suspend fun publishLegendaryAnnouncement(
        playerName: String,
        fish: CaughtFish,
        locationName: String
    ): Result<Unit> {
        val annId = "ann_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "announcements/$annId"
        return try {
            val uid = requireUserId()
            val rarity = FishRarity.fromId(fish.rarityId)
            if (!rarity.isAnnouncedGlobally) return Result.success(Unit)

            db.collection("announcements").document(annId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "playerName" to TextFilter.sanitizeDisplayName(playerName),
                        "fishName" to fish.name.take(60),
                        "rarity" to rarity.id,
                        "mutation" to fish.mutationId,
                        "weightKg" to fish.weightKg.toDouble().coerceAtLeast(0.1),
                        "oddsDenominator" to fish.oddsDenominator.coerceAtLeast(1),
                        "locationName" to locationName.take(40),
                        "scope" to "GLOBAL",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun docToRoomSummary(doc: DocumentSnapshot): RoomSummary? {
        val data = doc.data ?: return null
        val members = (data["memberUids"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        return RoomSummary(
            roomId = doc.id,
            roomCode = (data["roomCode"] as? String) ?: doc.id,
            roomName = (data["roomName"] as? String) ?: "Dermaga",
            hostUid = (data["hostUid"] as? String) ?: "",
            visibility = (data["visibility"] as? String) ?: "PUBLIC",
            memberCount = members.size,
            maxPlayers = (data["maxPlayers"] as? Number)?.toInt() ?: 5,
            memberUids = members,
            locationId = (data["locationId"] as? String) ?: FishingLocation.SUWUK.id,
            weatherId = (data["weather"] as? String) ?: WeatherType.CERAH.id
        )
    }

    private fun unwrapAndThrowFirestore(error: Throwable, op: OperationType, path: String): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser != null) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(chars[Random.nextInt(chars.length)]) }
        }
    }
}
