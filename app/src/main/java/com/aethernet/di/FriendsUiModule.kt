package com.aethernet.di

import com.aethernet.discovery.FriendAwareDiscoveryService
import com.aethernet.friends.actions.FriendActionsHandler
import com.aethernet.friends.repository.FriendsRepository
import com.aethernet.friends.service.FriendsService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * ═══════════════════════════════════════════════════════════════════════════════
 * FRIENDS UI MODULE
 * ═══════════════════════════════════════════════════════════════════════════════
 *
 * Provides UI-layer friend dependencies:
 * - FriendsRepository (UI-friendly wrapper for FriendsService + Discovery)
 * - FriendActionsHandler (Centralized action handler for ViewModels)
 *
 * Note: FriendsService and FriendAwareDiscoveryService are provided by NetworkModule.
 */
@Module
@InstallIn(SingletonComponent::class)
object FriendsUiModule {

    /**
     * Provides FriendsRepository - UI-friendly wrapper
     * Combines FriendsService + FriendAwareDiscoveryService for ViewModels
     */
    @Provides
    @Singleton
    fun provideFriendsRepository(
        friendsService: FriendsService,
        discoveryService: FriendAwareDiscoveryService
    ): FriendsRepository {
        return FriendsRepository(
            friendsService = friendsService,
            discoveryService = discoveryService
        )
    }

    /**
     * Provides FriendActionsHandler - Centralized action handler
     * Used across all friend-related ViewModels for consistent action handling
     */
    @Provides
    @Singleton
    fun provideFriendActionsHandler(
        friendsRepository: FriendsRepository
    ): FriendActionsHandler {
        return FriendActionsHandler(
            friendsRepository = friendsRepository
        )
    }
}
