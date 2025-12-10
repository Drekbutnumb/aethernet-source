package com.aethernet.friends.models

/**
 * Legacy friend models - Re-exported from data.entities for backward compatibility
 * 
 * All friend-related entities are now defined in com.aethernet.data.entities:
 * - FriendEntity (replaces Friend)
 * - FriendRequestEntity (replaces FriendRequest)
 * - PendingFriendAction (new offline queue)
 * - FriendshipStatus enum
 * - RequestDirection enum
 * - RequestStatus enum
 * - FriendActionType enum
 * - PendingActionStatus enum
 * 
 * FriendDao is now in com.aethernet.data.db.dao.FriendDao
 * PendingFriendActionDao is now in com.aethernet.data.db.dao.PendingFriendActionDao
 * 
 * All entities are part of AetherDatabase (version 10)
 */

// Re-export entity types
typealias Friend = com.aethernet.data.entities.FriendEntity
typealias FriendRequest = com.aethernet.data.entities.FriendRequestEntity
typealias FriendshipStatus = com.aethernet.data.entities.FriendshipStatus
typealias RequestDirection = com.aethernet.data.entities.RequestDirection
typealias RequestStatus = com.aethernet.data.entities.RequestStatus
typealias FriendActionType = com.aethernet.data.entities.FriendActionType
typealias PendingActionStatus = com.aethernet.data.entities.PendingActionStatus
typealias PendingFriendAction = com.aethernet.data.entities.PendingFriendAction

// Re-export DAOs  
typealias FriendDao = com.aethernet.data.db.dao.FriendDao
typealias PendingFriendActionDao = com.aethernet.data.db.dao.PendingFriendActionDao
