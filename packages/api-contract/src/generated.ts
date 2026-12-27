// Generated from openapi.json. Do not edit.
import { z } from "zod";

export const FavoriteRequestSchema = z.strictObject({
  isFavorite: z.boolean(),
});
export type FavoriteRequest = z.infer<typeof FavoriteRequestSchema>;

export const WatchedRequestSchema = z.strictObject({
  installmentId: z.string().uuid().nullable(),
  episodeId: z.string().uuid().nullable(),
  isPlayed: z.boolean(),
});
export type WatchedRequest = z.infer<typeof WatchedRequestSchema>;

export const WatchSummarySchema = z.strictObject({
  catalogUnits: z.number().int().min(0),
  releasedUnits: z.number().int().min(0),
  watchedReleasedUnits: z.number().int().min(0),
  isFullyWatched: z.boolean(),
  watchState: z.enum(["unwatched", "in-progress", "watched"]),
});
export type WatchSummary = z.infer<typeof WatchSummarySchema>;

export const ViewerUnitStateSchema = z.strictObject({
  stateId: z.string().uuid().nullable(),
  installmentId: z.string().uuid(),
  episodeId: z.string().uuid().nullable(),
  isReleased: z.boolean(),
  positionSeconds: z.number().int().min(0),
  durationSeconds: z.number().int().min(0).nullable(),
  isPlayed: z.boolean(),
  playedManually: z.boolean(),
  playedAt: z.string().nullable(),
  subtitleOffsetMs: z.number().int().nullable(),
  updatedAt: z.string().nullable(),
  revision: z.number().int().min(0).optional(),
});
export type ViewerUnitState = z.infer<typeof ViewerUnitStateSchema>;

export const InstallmentViewerStateSchema = z.strictObject({
  installmentId: z.string().uuid(),
  summary: WatchSummarySchema,
});
export type InstallmentViewerState = z.infer<typeof InstallmentViewerStateSchema>;

export const WorkViewerStateSchema = z.strictObject({
  workId: z.string().uuid(),
  isFavorite: z.boolean(),
  units: z.array(ViewerUnitStateSchema),
  summary: WatchSummarySchema,
  installments: z.array(InstallmentViewerStateSchema),
});
export type WorkViewerState = z.infer<typeof WorkViewerStateSchema>;

export const ActivityAuthorSchema = z.strictObject({
  id: z.string().uuid(),
  displayName: z.string(),
  avatarKey: z.string(),
});
export type ActivityAuthor = z.infer<typeof ActivityAuthorSchema>;

export const WorkActivityItemSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["comment", "review"]),
  body: z.string(),
  containsSpoilers: z.boolean(),
  rating: z.number().int().min(1).max(5).nullable(),
  parentId: z.string().uuid().nullable(),
  author: ActivityAuthorSchema,
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type WorkActivityItem = z.infer<typeof WorkActivityItemSchema>;

export const WorkActivityPageSchema = z.strictObject({
  workId: z.string().uuid(),
  items: z.array(WorkActivityItemSchema),
  ownReview: WorkActivityItemSchema.nullable().optional(),
  total: z.number().int().min(0),
  page: z.number().int().min(1),
  pageSize: z.number().int().min(1),
});
export type WorkActivityPage = z.infer<typeof WorkActivityPageSchema>;

export const ErrorSchema = z.strictObject({
  message: z.string(),
});
export type Error = z.infer<typeof ErrorSchema>;

export const UserSchema = z.strictObject({
  id: z.string(),
  name: z.string(),
  email: z.string(),
  role: z.enum(["owner", "admin", "member"]),
  accountId: z.string().uuid(),
  kind: z.enum(["admin", "family", "personal"]),
  avatarKey: z.string(),
  bio: z.string(),
  isAdmin: z.boolean(),
  updatedAt: z.string(),
});
export type User = z.infer<typeof UserSchema>;

export const EmailLoginSchema = z.strictObject({
  email: z.string(),
  password: z.string().min(1).max(1024),
  remember: z.boolean().optional(),
  installationId: z.string().uuid().optional(),
});
export type EmailLogin = z.infer<typeof EmailLoginSchema>;

export const AccountLoginSchema = z.strictObject({
  accountId: z.string().uuid(),
  password: z.string().min(1).max(1024),
  remember: z.boolean().optional(),
  installationId: z.string().uuid().optional(),
});
export type AccountLogin = z.infer<typeof AccountLoginSchema>;

export const LoginRequestSchema = z.union([EmailLoginSchema, AccountLoginSchema]);
export type LoginRequest = z.infer<typeof LoginRequestSchema>;

export const SessionSchema = z.strictObject({
  user: UserSchema,
  expiresAt: z.string(),
});
export type Session = z.infer<typeof SessionSchema>;

export const LoginResponseSchema = z.strictObject({
  token: z.string(),
  user: UserSchema,
  expiresAt: z.string(),
  renewalToken: z.string().optional(),
});
export type LoginResponse = z.infer<typeof LoginResponseSchema>;

export const ArtworkSchema = z.strictObject({
  id: z.string().uuid(),
  url: z.string(),
  mimeType: z.string(),
  width: z.number().int(),
  height: z.number().int(),
  byteSize: z.number().int(),
  sha256: z.string(),
  originalFilename: z.string(),
  focalX: z.number().int(),
  focalY: z.number().int(),
});
export type Artwork = z.infer<typeof ArtworkSchema>;

export const ScoreSummarySchema = z.strictObject({
  rating: z.number().nullable(),
  scored: z.number().int(),
  total: z.number().int(),
});
export type ScoreSummary = z.infer<typeof ScoreSummarySchema>;

export const WorkSummarySchema = z.strictObject({
  id: z.string().uuid(),
  canonicalTitle: z.string(),
  titleAr: z.string().nullable(),
  summary: z.string(),
  releaseYear: z.number().int().nullable(),
  format: z.enum(["animated", "live-action"]),
  audience: z.enum(["general", "teen", "young-adult", "adult"]),
  age: z.string(),
  poster: ArtworkSchema.nullable(),
  installmentCount: z.number().int(),
  episodeCount: z.number().int(),
  isPrivate: z.boolean(),
  score: ScoreSummarySchema,
  banner: ArtworkSchema.nullable(),
  logo: ArtworkSchema.nullable(),
  playbackPolicy: z.enum(["torrents-allowed", "files-only"]).optional(),
  dubLanguages: z.array(z.string()).optional(),
  dubbingNotes: z.string().optional(),
  workflowStatus: z.enum(["draft", "in_review", "approved", "published", "archived"]).optional(),
  languages: z.array(z.string()).optional(),
});
export type WorkSummary = z.infer<typeof WorkSummarySchema>;

export const UpcomingInstallmentSchema = z.strictObject({
  id: z.string().uuid(),
  workId: z.string().uuid(),
  workTitle: z.string(),
  workTitleAr: z.string().nullable(),
  title: z.string(),
  summary: z.string().nullable().optional(),
  kind: z.enum(["season", "movie", "special"]),
  releaseDate: z.string().nullable(),
  runtimeMinutes: z.number().int().nullable(),
  episodeCount: z.number().int(),
  poster: ArtworkSchema.nullable(),
  banner: ArtworkSchema.nullable().optional(),
  score: ScoreSummarySchema,
  languages: z.array(z.string()).optional(),
});
export type UpcomingInstallment = z.infer<typeof UpcomingInstallmentSchema>;

export const HomeViewingItemSchema = z.strictObject({
  work: WorkSummarySchema,
  installmentId: z.string().uuid(),
  installmentTitle: z.string(),
  episodeId: z.string().uuid().nullable(),
  episodeNumber: z.string().nullable(),
  episodeTitle: z.string().nullable(),
  releaseDate: z.string().nullable(),
  artwork: ArtworkSchema.nullable(),
  hasLinkedFile: z.boolean().nullable().optional(),
  startsNewSeason: z.boolean().nullable().optional(),
  positionSeconds: z.number().int().min(0),
  durationSeconds: z.number().int().nullable(),
  isPlayed: z.boolean(),
});
export type HomeViewingItem = z.infer<typeof HomeViewingItemSchema>;

export const ReleaseEntrySchema = z.strictObject({
  id: z.string().uuid(),
  workId: z.string().uuid(),
  workTitle: z.string(),
  workTitleAr: z.string().nullable(),
  installmentId: z.string().uuid(),
  installmentTitle: z.string().nullable(),
  installmentKind: z.string(),
  episodeNumber: z.string().nullable(),
  title: z.string().nullable(),
  kind: z.enum(["installment", "episode"]),
  releaseDate: z.iso.date().nullable(),
  status: z.string(),
  runtimeMinutes: z.number().int().nullable(),
  episodeCount: z.number().int().min(0).nullable(),
  work: WorkSummarySchema.optional(),
  installment: UpcomingInstallmentSchema.optional(),
  viewing: HomeViewingItemSchema.nullable().optional(),
  poster: ArtworkSchema.nullable(),
});
export type ReleaseEntry = z.infer<typeof ReleaseEntrySchema>;

export const ReleasesPageSchema = z.strictObject({
  items: z.array(ReleaseEntrySchema),
  total: z.number().int().min(0),
  page: z.number().int().min(1).max(100000),
  pageSize: z.number().int().min(1).max(100),
  years: z.array(z.number().int().min(1).max(9999)),
  days: z.array(
    z.strictObject({
      date: z.iso.date(),
      count: z.number().int().min(1),
      previews: z.array(ReleaseEntrySchema).optional(),
    }),
  ),
  asOf: z.iso.date(),
});
export type ReleasesPage = z.infer<typeof ReleasesPageSchema>;

export const ArtworkAssignmentSchema = z.strictObject({
  id: z.string().uuid(),
  url: z.string(),
  mimeType: z.string(),
  width: z.number().int(),
  height: z.number().int(),
  role: z.enum(["poster", "banner", "logo", "profile", "still"]),
  isPrimary: z.boolean(),
  byteSize: z.number().int(),
  sha256: z.string(),
  originalFilename: z.string(),
  focalX: z.number().int(),
  focalY: z.number().int(),
});
export type ArtworkAssignment = z.infer<typeof ArtworkAssignmentSchema>;

export const VocabularySchema = z.strictObject({
  id: z.string().uuid(),
  slug: z.string(),
  labelEn: z.string(),
  labelAr: z.string(),
  descriptionEn: z.string(),
  descriptionAr: z.string(),
});
export type Vocabulary = z.infer<typeof VocabularySchema>;

export const ExternalIdsSchema = z.strictObject({
  tmdbId: z.number().int().nullable(),
  imdbId: z.string().nullable(),
  anilistId: z.number().int().nullable(),
  malId: z.number().int().nullable(),
});
export type ExternalIds = z.infer<typeof ExternalIdsSchema>;

export const ScoresSchema = z.strictObject({
  story: z.number().nullable(),
  characters: z.number().nullable(),
  depth: z.number().nullable(),
  worldBuilding: z.number().nullable(),
  originality: z.number().nullable(),
  craft: z.number().nullable(),
  updatedAt: z.string(),
});
export type Scores = z.infer<typeof ScoresSchema>;

export const ClassificationSchema = z.strictObject({
  audience: z.enum(["general", "teen", "young-adult", "adult"]),
  age: z.string(),
  sexualityRisk: z.enum(["none", "low", "medium", "high"]),
  behavioralRisk: z.enum(["none", "low", "medium", "high"]),
  theologyRisk: z.enum(["none", "low", "medium", "high"]),
});
export type Classification = z.infer<typeof ClassificationSchema>;

export const MediaTrackSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["video", "audio", "subtitle"]),
  streamIndex: z.number().int().nullable(),
  language: z.string().nullable(),
  codec: z.string().nullable(),
  title: z.string().nullable(),
  isDefault: z.boolean(),
  isForced: z.boolean(),
  source: z.enum(["embedded", "external"]).optional(),
  isHearingImpaired: z.boolean().optional(),
});
export type MediaTrack = z.infer<typeof MediaTrackSchema>;

export const MediaFileSchema = z.strictObject({
  id: z.string().uuid(),
  durationSeconds: z.number().int().nullable(),
  jellyfinLinked: z.boolean(),
  tracks: z.array(MediaTrackSchema),
});
export type MediaFile = z.infer<typeof MediaFileSchema>;

export const EpisodeSchema = z.strictObject({
  id: z.string().uuid(),
  number: z.string(),
  position: z.number().int(),
  title: z.string().nullable(),
  summary: z.string(),
  releaseDate: z.iso.date().nullable(),
  runtimeMinutes: z.number().int().nullable(),
  releaseState: z.enum(["unknown", "upcoming", "released"]),
  hasMediaFile: z.boolean(),
  classification: ClassificationSchema,
  artwork: z.array(ArtworkAssignmentSchema),
  mediaFiles: z.array(MediaFileSchema),
  createdAt: z.string(),
  updatedAt: z.string(),
  still: ArtworkSchema.nullable().optional(),
});
export type Episode = z.infer<typeof EpisodeSchema>;

export const ClassificationOverridesSchema = z.strictObject({
  audience: z.enum(["general", "teen", "young-adult", "adult"]).nullable(),
  age: z.string().nullable(),
  sexualityRisk: z.enum(["none", "low", "medium", "high"]).nullable(),
  behavioralRisk: z.enum(["none", "low", "medium", "high"]).nullable(),
  theologyRisk: z.enum(["none", "low", "medium", "high"]).nullable(),
});
export type ClassificationOverrides = z.infer<typeof ClassificationOverridesSchema>;

export const ExternalReferenceSchema = z.strictObject({
  id: z.string().uuid(),
  provider: z.string(),
  externalId: z.string(),
  url: z.string().nullable(),
});
export type ExternalReference = z.infer<typeof ExternalReferenceSchema>;

export const InstallmentSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["season", "movie", "special"]),
  position: z.number().int(),
  title: z.string(),
  summary: z.string(),
  releaseDate: z.iso.date().nullable(),
  runtimeMinutes: z.number().int().nullable(),
  status: z.enum(["announced", "airing", "completed", "unknown"]),
  externalIds: ExternalIdsSchema,
  scores: ScoresSchema.nullable(),
  hasMediaFile: z.boolean(),
  artwork: z.array(ArtworkAssignmentSchema),
  episodes: z.array(EpisodeSchema),
  classification: ClassificationSchema,
  classificationOverrides: ClassificationOverridesSchema,
  releaseState: z.enum(["unknown", "upcoming", "released"]),
  externalReferences: z.array(ExternalReferenceSchema),
  mediaFiles: z.array(MediaFileSchema),
  createdAt: z.string(),
  updatedAt: z.string(),
  languages: z.array(z.string()).optional(),
});
export type Installment = z.infer<typeof InstallmentSchema>;

export const AliasSchema = z.strictObject({
  title: z.string(),
  language: z.string().nullable(),
  isPreferred: z.boolean(),
  id: z.string().uuid(),
  script: z.string().nullable(),
});
export type Alias = z.infer<typeof AliasSchema>;

export const EntityAliasSchema = z.strictObject({
  alias: z.string(),
  language: z.string().nullable(),
});
export type EntityAlias = z.infer<typeof EntityAliasSchema>;

export const ContributionSchema = z.strictObject({
  id: z.string().uuid(),
  name: z.string(),
  kind: z.string(),
  role: z.string(),
  roleLabelEn: z.string(),
  roleLabelAr: z.string(),
  description: z.string(),
  aliases: z.array(EntityAliasSchema),
  artwork: z.array(ArtworkAssignmentSchema),
  isPrimary: z.boolean(),
  position: z.number().int(),
  roleId: z.string().uuid(),
  roleDescriptionEn: z.string(),
  roleDescriptionAr: z.string(),
  languages: z.array(z.string()).optional(),
});
export type Contribution = z.infer<typeof ContributionSchema>;

export const RelationSchema = z.strictObject({
  id: z.string().uuid(),
  workId: z.string().uuid(),
  canonicalTitle: z.string(),
  titleAr: z.string().nullable(),
  kind: z.string(),
  direction: z.enum(["outgoing", "incoming"]),
  notes: z.string(),
});
export type Relation = z.infer<typeof RelationSchema>;

export const PlanetSchema = z.strictObject({
  id: z.string().uuid(),
  slug: z.string(),
  nameAr: z.string(),
  nameEn: z.string().nullable(),
  artworkId: z.string().uuid().nullable().optional(),
  icon: z.string(),
  description: z.string(),
  primaryColor: z.string(),
  secondaryColor: z.string(),
  featuredRank: z.number().int().nullable(),
});
export type Planet = z.infer<typeof PlanetSchema>;

export const AwardOrganizationSchema = z.strictObject({
  id: z.string().uuid(),
  slug: z.string(),
  nameAr: z.string(),
  nameEn: z.string().nullable(),
  description: z.string(),
  websiteUrl: z.string().nullable(),
});
export type AwardOrganization = z.infer<typeof AwardOrganizationSchema>;

export const AwardCategorySchema = z.strictObject({
  id: z.string().uuid(),
  slug: z.string(),
  nameAr: z.string(),
  nameEn: z.string().nullable(),
  description: z.string(),
});
export type AwardCategory = z.infer<typeof AwardCategorySchema>;

export const AwardCeremonySchema = z.strictObject({
  id: z.string().uuid(),
  year: z.number().int(),
  edition: z.number().int().nullable(),
  label: z.string(),
  heldOn: z.iso.date().nullable(),
  sourceUrl: z.string().nullable(),
});
export type AwardCeremony = z.infer<typeof AwardCeremonySchema>;

export const AwardRecognitionSchema = z.strictObject({
  id: z.string().uuid(),
  installmentId: z.string().uuid().nullable(),
  organizationSlug: z.string(),
  organizationName: z.string(),
  category: z.string(),
  year: z.number().int().nullable(),
  result: z.enum(["winner", "nominee"]),
  isFeatured: z.boolean(),
  sourceUrl: z.string().nullable(),
  notes: z.string().nullable(),
  position: z.number().int(),
  organization: AwardOrganizationSchema.nullable(),
  awardCategory: AwardCategorySchema.nullable(),
  ceremony: AwardCeremonySchema.nullable(),
});
export type AwardRecognition = z.infer<typeof AwardRecognitionSchema>;

export const TrailerSchema = z.strictObject({
  id: z.string().uuid(),
  youtubeVideoId: z.string(),
  title: z.string(),
  language: z.string().nullable(),
  isPrimary: z.boolean(),
  position: z.number().int(),
});
export type Trailer = z.infer<typeof TrailerSchema>;

export const WorkDetailSchema = z.strictObject({
  id: z.string().uuid(),
  canonicalTitle: z.string(),
  titleAr: z.string().nullable(),
  summary: z.string(),
  releaseYear: z.number().int().nullable(),
  format: z.enum(["animated", "live-action"]),
  audience: z.enum(["general", "teen", "young-adult", "adult"]),
  age: z.string(),
  poster: ArtworkSchema.nullable(),
  installmentCount: z.number().int(),
  episodeCount: z.number().int(),
  contentWarnings: z.string().nullable(),
  analysisNotes: z.string().nullable(),
  sexualityRisk: z.enum(["none", "low", "medium", "high"]),
  behavioralRisk: z.enum(["none", "low", "medium", "high"]),
  theologyRisk: z.enum(["none", "low", "medium", "high"]),
  externalIds: ExternalIdsSchema,
  aliases: z.array(AliasSchema),
  trivia: z.array(z.string()),
  genres: z.array(VocabularySchema),
  contributions: z.array(ContributionSchema),
  relations: z.array(RelationSchema),
  artwork: z.array(ArtworkAssignmentSchema),
  installments: z.array(InstallmentSchema),
  curatorNotes: z.string(),
  qualityScore: z.number().int(),
  verifiedAt: z.string().nullable(),
  createdAt: z.string(),
  updatedAt: z.string(),
  externalReferences: z.array(ExternalReferenceSchema),
  tones: z.array(VocabularySchema),
  tags: z.array(VocabularySchema),
  countries: z.array(VocabularySchema),
  planets: z.array(PlanetSchema),
  awards: z.array(AwardRecognitionSchema),
  sortTitle: z.string(),
  isPrivate: z.boolean(),
  score: ScoreSummarySchema,
  banner: ArtworkSchema.nullable(),
  logo: ArtworkSchema.nullable(),
  playbackPolicy: z.enum(["torrents-allowed", "files-only"]).optional(),
  dubLanguages: z.array(z.string()).optional(),
  dubbingNotes: z.string().optional(),
  workflowStatus: z.enum(["draft", "in_review", "approved", "published", "archived"]).optional(),
  trailers: z.array(TrailerSchema).optional(),
  languages: z.array(z.string()).optional(),
});
export type WorkDetail = z.infer<typeof WorkDetailSchema>;

export const WorkPageSchema = z.strictObject({
  items: z.array(WorkSummarySchema),
  page: z.number().int(),
  pageSize: z.number().int(),
  total: z.number().int(),
});
export type WorkPage = z.infer<typeof WorkPageSchema>;

export const CatalogPlanetSchema = z.strictObject({
  description: z.string().nullable().optional(),
  id: z.string().uuid(),
  slug: z.string(),
  nameAr: z.string(),
  nameEn: z.string().nullable(),
  artworkId: z.string().uuid().nullable().optional(),
  icon: z.string(),
  primaryColor: z.string(),
  secondaryColor: z.string(),
  count: z.number().int(),
});
export type CatalogPlanet = z.infer<typeof CatalogPlanetSchema>;

export const CatalogFiltersSchema = z.strictObject({
  genres: z.array(VocabularySchema),
  formats: z.array(z.string()),
  audiences: z.array(z.string()),
  statuses: z.array(z.string()),
  yearMin: z.number().int().nullable(),
  yearMax: z.number().int().nullable(),
  planets: z.array(CatalogPlanetSchema),
});
export type CatalogFilters = z.infer<typeof CatalogFiltersSchema>;

export const FamilyActivitySchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["comment", "review"]),
  body: z.string(),
  containsSpoilers: z.boolean(),
  rating: z.number().int().nullable(),
  createdAt: z.string(),
  authorName: z.string(),
  avatarKey: z.string(),
  work: WorkSummarySchema,
});
export type FamilyActivity = z.infer<typeof FamilyActivitySchema>;

export const EpisodesPageSchema = z.strictObject({
  items: z.array(HomeViewingItemSchema),
  total: z.number().int().min(0),
  page: z.number().int().min(1),
  pageSize: z.number().int().min(1),
});
export type EpisodesPage = z.infer<typeof EpisodesPageSchema>;

export const AwardEntrySchema = z.strictObject({
  id: z.string(),
  workId: z.string(),
  installmentId: z.string().nullable(),
  title: z.string(),
  installmentTitle: z.string().nullable(),
  category: z.string(),
  categoryKey: z.string(),
  result: z.enum(["winner", "nominee"]),
  year: z.number().int().nullable(),
  posterId: z.string().nullable(),
  work: WorkSummarySchema.optional(),
});
export type AwardEntry = z.infer<typeof AwardEntrySchema>;

export const AwardProgramSchema = z.strictObject({
  slug: z.string(),
  name: z.string(),
  workCount: z.number().int(),
  years: z.array(z.string()),
  selectedYear: z.string().nullable(),
  totalEntries: z.number().int(),
  entries: z.array(AwardEntrySchema),
});
export type AwardProgram = z.infer<typeof AwardProgramSchema>;

export const AwardsPageSchema = z.strictObject({
  totalPrograms: z.number().int(),
  programs: z.array(AwardProgramSchema),
});
export type AwardsPage = z.infer<typeof AwardsPageSchema>;

export const RecommendationReasonSchema = z.strictObject({
  key: z.string(),
  label: z.string(),
  weight: z.number().min(0),
  similarity: z.number().min(0).max(100),
  shared: z.array(z.string()),
});
export type RecommendationReason = z.infer<typeof RecommendationReasonSchema>;

export const WorkMatchSchema = z.strictObject({
  workId: z.string().uuid(),
  percentage: z.number().int().min(0).max(100),
  reasons: z.array(RecommendationReasonSchema),
});
export type WorkMatch = z.infer<typeof WorkMatchSchema>;

export const RecommendationPageSchema = z.strictObject({
  items: z.array(WorkSummarySchema),
  basis: z.enum(["related", "personal", "editorial"]),
  algorithm: z.string().optional(),
  matches: z.array(WorkMatchSchema).optional(),
});
export type RecommendationPage = z.infer<typeof RecommendationPageSchema>;

export const HomeFeedSchema = z.strictObject({
  nextUp: z.array(HomeViewingItemSchema).optional(),
  followingEpisodes: z.array(HomeViewingItemSchema).optional(),
  recommendations: RecommendationPageSchema.optional(),
  featured: z.array(WorkSummarySchema).optional(),
  recentEpisodes: z.array(HomeViewingItemSchema).optional(),
  resume: z.array(HomeViewingItemSchema).optional(),
  comments: z.array(FamilyActivitySchema),
  upcoming: z.array(UpcomingInstallmentSchema),
});
export type HomeFeed = z.infer<typeof HomeFeedSchema>;

export const CatalogCriteriaSchema = z.strictObject({
  story: z.number().nullable(),
  characters: z.number().nullable(),
  depth: z.number().nullable(),
  worldBuilding: z.number().nullable(),
  originality: z.number().nullable(),
  craft: z.number().nullable(),
});
export type CatalogCriteria = z.infer<typeof CatalogCriteriaSchema>;

export const EntityContributionRoleSchema = z.strictObject({
  entityId: z.string().uuid(),
  value: z.string(),
  label: z.string(),
});
export type EntityContributionRole = z.infer<typeof EntityContributionRoleSchema>;

export const CatalogEntrySchema = z.strictObject({
  watchProgress: z
    .strictObject({
      releasedUnits: z.number().int().min(0),
      watchedReleasedUnits: z.number().int().min(0),
    })
    .optional(),
  work: WorkSummarySchema,
  installment: UpcomingInstallmentSchema.nullable(),
  classification: ClassificationSchema,
  status: z.string(),
  watchState: z.string(),
  criteria: CatalogCriteriaSchema,
  contributionRoles: z.array(EntityContributionRoleSchema).optional(),
  groupKey: z.string().optional(),
  matchedAlias: z.string().max(200).optional(),
});
export type CatalogEntry = z.infer<typeof CatalogEntrySchema>;

export const CatalogPageSchema = z.strictObject({
  groups: z
    .array(
      z.strictObject({
        key: z.string(),
        count: z.number().int(),
      }),
    )
    .optional(),
  items: z.array(CatalogEntrySchema),
  total: z.number().int(),
  page: z.number().int(),
  pageSize: z.number().int(),
});
export type CatalogPage = z.infer<typeof CatalogPageSchema>;

export const FacetOptionSchema = z.strictObject({
  description: z.string().nullable().optional(),
  entityCreatedAt: z.string().optional(),
  artworkId: z.string().uuid().nullable().optional(),
  value: z.string(),
  label: z.string(),
  count: z.number().int(),
  roles: z
    .array(
      z.strictObject({
        value: z.string(),
        label: z.string(),
        languages: z.array(z.string()).optional(),
      }),
    )
    .optional(),
  languages: z.array(z.string()).optional(),
  searchTerms: z.array(z.string()).optional(),
});
export type FacetOption = z.infer<typeof FacetOptionSchema>;

export const FacetGroupSchema = z.strictObject({
  key: z.string(),
  label: z.string(),
  options: z.array(FacetOptionSchema),
});
export type FacetGroup = z.infer<typeof FacetGroupSchema>;

export const FacetCatalogSchema = z.strictObject({
  groups: z.array(FacetGroupSchema),
  yearMin: z.number().int().nullable(),
  yearMax: z.number().int().nullable(),
});
export type FacetCatalog = z.infer<typeof FacetCatalogSchema>;

export const FacetSelectionSchema = z.strictObject({
  key: z.string(),
  required: z.array(z.string()).optional(),
  include: z.array(z.string()),
  exclude: z.array(z.string()),
});
export type FacetSelection = z.infer<typeof FacetSelectionSchema>;

export const BrowseFiltersSchema = z.strictObject({
  requireBannerAndLogo: z.boolean().optional(),
  facets: z.array(FacetSelectionSchema),
  maximumRating: z.number().min(0).max(10).optional(),
  minimumRating: z.number(),
  minimumScores: z.strictObject({
    story: z.number(),
    characters: z.number(),
    depth: z.number(),
    worldBuilding: z.number(),
    originality: z.number(),
    craft: z.number(),
  }),
});
export type BrowseFilters = z.infer<typeof BrowseFiltersSchema>;

export const ProfileUpdateSchema = z.strictObject({
  name: z.string().min(1).max(80),
  bio: z.string().max(500),
  avatarKey: z.enum([
    "nahhasio-library.svg",
    "nahhasio-orbit.svg",
    "anon-1.png",
    "anon-10.png",
    "anon-2.png",
    "anon-3.png",
    "anon-4.png",
    "anon-5.png",
    "anon-6.png",
    "anon-7.png",
    "anon-8.png",
    "anon-9.png",
    "avatar-1.png",
    "bighero6-1.png",
    "bighero6-2.png",
    "brave-1.png",
    "cars-1.png",
    "cars-2.png",
    "coco-1.png",
    "donaldduck-1.png",
    "donaldduck-2.png",
    "frozen-1.png",
    "frozen-2.png",
    "frozen-3.png",
    "iceage-1.png",
    "iceage-2.png",
    "iceage-3.png",
    "iceage-4.png",
    "iceage-5.png",
    "insideout-1.png",
    "insideout-2.png",
    "insideout-3.png",
    "insideout-4.png",
    "invinsible-1.png",
    "invinsible-2.png",
    "invinsible-3.png",
    "invinsible-4.png",
    "invinsible-5.png",
    "invinsible-6.png",
    "invinsible-7.png",
    "iron-man.png",
    "mickey-1.png",
    "mickey-2.png",
    "mickey-3.png",
    "minimal-animal-1.png",
    "minimal-animal-10.png",
    "minimal-animal-11.png",
    "minimal-animal-12.png",
    "minimal-animal-2.png",
    "minimal-animal-3.png",
    "minimal-animal-4.png",
    "minimal-animal-5.png",
    "minimal-animal-6.png",
    "minimal-animal-7.png",
    "minimal-animal-8.png",
    "minimal-animal-9.png",
    "monsters-1.png",
    "monsters-2.png",
    "ralph-1.png",
    "ratatouille-1.png",
    "sonic-1.png",
    "sonic-2.png",
    "sonic-3.png",
    "spider-man.png",
    "square-aspect/3below-1.png",
    "square-aspect/3below-2.png",
    "square-aspect/3below-3.png",
    "square-aspect/bossbaby-1.png",
    "square-aspect/bossbaby-2.png",
    "square-aspect/bossbaby-3.png",
    "square-aspect/bossbaby-4.png",
    "square-aspect/bot-1.png",
    "square-aspect/bot-2.png",
    "square-aspect/bot-3.png",
    "square-aspect/bot-4.png",
    "square-aspect/bot-5.png",
    "square-aspect/minimal-1.png",
    "square-aspect/minimal-10.png",
    "square-aspect/minimal-11.png",
    "square-aspect/minimal-12.png",
    "square-aspect/minimal-2.png",
    "square-aspect/minimal-3.png",
    "square-aspect/minimal-4.png",
    "square-aspect/minimal-5.png",
    "square-aspect/minimal-6.png",
    "square-aspect/minimal-7.png",
    "square-aspect/minimal-8.png",
    "square-aspect/minimal-9.png",
    "square-aspect/skylanders-1.png",
    "square-aspect/skylanders-2.png",
    "square-aspect/skylanders-3.png",
    "square-aspect/skylanders-4.png",
    "square-aspect/trollhunter-1.png",
    "square-aspect/trollhunter-2.png",
    "square-aspect/trollhunter-3.png",
    "square-aspect/trollhunter-4.png",
    "square-aspect/trollhunter-5.png",
    "starwars-1.png",
    "starwars-2.png",
    "starwars-3.png",
    "starwars-4.png",
    "starwars-5.png",
    "starwars-6.png",
    "toystory-1.png",
    "toystory-2.png",
    "toystory-3.png",
    "toystory-4.png",
    "up-1.png",
    "up-2.png",
    "wall-e.png",
    "wolverine.png",
    "zootopia-1.png",
    "zootopia-2.png",
  ]),
  updatedAt: z.string(),
});
export type ProfileUpdate = z.infer<typeof ProfileUpdateSchema>;

export const PasswordUpdateSchema = z.strictObject({
  currentPassword: z.string().min(1).max(128),
  newPassword: z.string().min(6).max(128),
});
export type PasswordUpdate = z.infer<typeof PasswordUpdateSchema>;

export const AccountMessageSchema = z.strictObject({
  message: z.string(),
});
export type AccountMessage = z.infer<typeof AccountMessageSchema>;

export const AdminWorkSchema = z.strictObject({
  id: z.string().uuid(),
  canonicalTitle: z.string(),
  titleAr: z.string().nullable(),
  releaseYear: z.number().int().nullable(),
  format: z.enum(["animated", "live-action"]),
  workflow: z.enum(["draft", "in_review", "approved", "published", "archived"]),
  isPrivate: z.boolean(),
  updatedAt: z.string(),
  verifiedAt: z.string().nullable(),
  isSeries: z.boolean(),
  installmentCount: z.number().int().min(0),
  episodeCount: z.number().int().min(0),
  posterId: z.string().uuid().nullable(),
});
export type AdminWork = z.infer<typeof AdminWorkSchema>;

export const AdminWorksPageSchema = z.strictObject({
  items: z.array(AdminWorkSchema),
  total: z.number().int().min(0),
  page: z.number().int().min(1).max(100000),
  pageSize: z.number().int().min(1).max(100),
});
export type AdminWorksPage = z.infer<typeof AdminWorksPageSchema>;

export const WorkFieldsSchema = z.strictObject({
  canonicalTitle: z.string().min(1).max(1000),
  sortTitle: z.string().min(1).max(1000),
  titleAr: z.string().max(1000).nullable(),
  summary: z.string().max(100000),
  contentWarnings: z.string().max(100000).nullable(),
  analysisNotes: z.string().max(100000).nullable(),
  curatorNotes: z.string().max(100000),
  releaseYear: z.number().int().min(1).max(9999).nullable(),
  format: z.enum(["animated", "live-action"]),
  workflow: z.enum(["draft", "in_review", "approved", "published", "archived"]),
  audience: z.enum(["general", "teen", "young-adult", "adult"]),
  age: z.enum(["all", "7+", "10+", "13+", "16+", "18+"]),
  sexualityRisk: z.enum(["none", "low", "medium", "high"]),
  behavioralRisk: z.enum(["none", "low", "medium", "high"]),
  theologyRisk: z.enum(["none", "low", "medium", "high"]),
  isPrivate: z.boolean(),
});
export type WorkFields = z.infer<typeof WorkFieldsSchema>;

export const WorkDraftSchema = z.strictObject({
  id: z.string().uuid(),
  revision: z.string().min(64).max(64),
  fields: WorkFieldsSchema,
});
export type WorkDraft = z.infer<typeof WorkDraftSchema>;

export const WorkDocumentSchema = z.strictObject({
  id: z.string().uuid(),
  revision: z.string().min(64).max(64),
  fields: WorkFieldsSchema,
  posterId: z.string().uuid().nullable(),
  installmentCount: z.number().int().min(0),
  episodeCount: z.number().int().min(0),
});
export type WorkDocument = z.infer<typeof WorkDocumentSchema>;

export const WorkDocumentsSchema = z.strictObject({
  documents: z.array(WorkDocumentSchema),
});
export type WorkDocuments = z.infer<typeof WorkDocumentsSchema>;

export const WorkReadRequestSchema = z.strictObject({
  ids: z.array(z.string().uuid()),
});
export type WorkReadRequest = z.infer<typeof WorkReadRequestSchema>;

export const WorkReviewRequestSchema = z.strictObject({
  documents: z.array(WorkDraftSchema),
});
export type WorkReviewRequest = z.infer<typeof WorkReviewRequestSchema>;

export const WorkSaveRequestSchema = z.strictObject({
  documents: z.array(WorkDraftSchema),
  ticket: z.string().max(100),
});
export type WorkSaveRequest = z.infer<typeof WorkSaveRequestSchema>;

export const WorkChangeSchema = z.strictObject({
  field: z.enum([
    "canonicalTitle",
    "sortTitle",
    "titleAr",
    "summary",
    "contentWarnings",
    "analysisNotes",
    "curatorNotes",
    "releaseYear",
    "format",
    "workflow",
    "audience",
    "age",
    "sexualityRisk",
    "behavioralRisk",
    "theologyRisk",
    "isPrivate",
  ]),
  before: z.string(),
  after: z.string(),
});
export type WorkChange = z.infer<typeof WorkChangeSchema>;

export const ReviewedWorkSchema = z.strictObject({
  id: z.string().uuid(),
  revision: z.string().min(64).max(64),
  fields: WorkFieldsSchema,
  changes: z.array(WorkChangeSchema),
});
export type ReviewedWork = z.infer<typeof ReviewedWorkSchema>;

export const WorkReviewSchema = z.strictObject({
  documents: z.array(ReviewedWorkSchema),
  ticket: z.string().max(100),
  expiresAt: z.number().int().min(0),
});
export type WorkReview = z.infer<typeof WorkReviewSchema>;

export const WorkSavedSchema = z.strictObject({
  saved: z.number().int().min(0),
  documents: z.array(WorkDocumentSchema),
});
export type WorkSaved = z.infer<typeof WorkSavedSchema>;

export const CatalogSnapshotSchema = z.strictObject({
  document: z.strictObject({
    id: z.string().uuid().optional(),
    canonicalTitle: z.string().min(1),
    sortTitle: z.string().optional(),
    titleAr: z.union([z.string(), z.null()]).optional(),
    summary: z.string().optional(),
    contentWarnings: z.union([z.string(), z.null()]).optional(),
    analysisNotes: z.union([z.string(), z.null()]).optional(),
    curatorNotes: z.string().optional(),
    releaseYear: z.union([z.number().int().min(1800).max(2200), z.null()]).optional(),
    format: z.enum(["animated", "live-action"]).optional(),
    isPrivate: z.boolean().optional(),
    workflowStatus: z.enum(["draft", "in_review", "approved", "published", "archived"]).optional(),
    playbackPolicy: z.enum(["torrents-allowed", "files-only"]).optional(),
    languages: z.array(z.string()).optional(),
    dubLanguages: z.array(z.string()).optional(),
    dubbingNotes: z.string().max(20000).optional(),
    trailers: z
      .array(
        z.strictObject({
          id: z.string().uuid().optional(),
          youtubeVideoId: z.string(),
          title: z.string().max(300).optional(),
          language: z.union([z.string(), z.null()]).optional(),
          isPrimary: z.boolean().optional(),
          position: z.number().int().min(0).max(9007199254740991).optional(),
        }),
      )
      .optional(),
    qualityScore: z.number().int().min(0).max(9007199254740991).optional(),
    audience: z.enum(["general", "teen", "young-adult", "adult"]).optional(),
    age: z.enum(["all", "7+", "10+", "13+", "16+", "18+"]).optional(),
    sexualityRisk: z.enum(["none", "low", "medium", "high"]).optional(),
    behavioralRisk: z.enum(["none", "low", "medium", "high"]).optional(),
    theologyRisk: z.enum(["none", "low", "medium", "high"]).optional(),
    tmdbId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
    imdbId: z.union([z.string(), z.null()]).optional(),
    anilistId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
    malId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
    aliases: z.array(z.string().min(1)).optional(),
    trivia: z.array(z.string().min(1)).optional(),
    genres: z.array(z.string().min(1)).optional(),
    tones: z.array(z.string().min(1)).optional(),
    tags: z.array(z.string().min(1)).optional(),
    countries: z.array(z.string().min(1)).optional(),
    planets: z.array(z.string().min(1)).optional(),
    credits: z
      .array(
        z.strictObject({
          entity: z.string().min(1),
          role: z.string().min(1),
          isPrimary: z.boolean().optional(),
          position: z.number().int().min(0).max(9007199254740991).optional(),
          languages: z.array(z.string()).optional(),
        }),
      )
      .optional(),
    externalIds: z
      .array(
        z.strictObject({
          provider: z.string().min(1),
          externalId: z.string().min(1),
          url: z.union([z.string(), z.null()]).optional(),
        }),
      )
      .optional(),
    relations: z
      .array(
        z.strictObject({
          target: z.string().min(1),
          kind: z.enum([
            "sequel",
            "adaptation",
            "spin-off",
            "side-story",
            "compilation",
            "alternative",
            "related",
          ]),
          notes: z.string().optional(),
        }),
      )
      .optional(),
    media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
    installments: z
      .array(
        z.strictObject({
          id: z.string().uuid().optional(),
          kind: z.enum(["season", "movie", "special"]).optional(),
          position: z.number().int().min(0).max(9007199254740991).optional(),
          title: z.string().min(1),
          languages: z.union([z.array(z.string()), z.null()]).optional(),
          summary: z.string().optional(),
          status: z.enum(["announced", "airing", "completed", "unknown"]).optional(),
          releaseDate: z.union([z.string(), z.null()]).optional(),
          runtimeMinutes: z
            .union([z.number().int().min(0).max(9007199254740991), z.null()])
            .optional(),
          audienceOverride: z.union([z.string(), z.null()]).optional(),
          ageOverride: z.union([z.string(), z.null()]).optional(),
          sexualityRiskOverride: z.union([z.string(), z.null()]).optional(),
          behavioralRiskOverride: z.union([z.string(), z.null()]).optional(),
          theologyRiskOverride: z.union([z.string(), z.null()]).optional(),
          tmdbId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
          imdbId: z.union([z.string(), z.null()]).optional(),
          anilistId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
          malId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
          score: z
            .strictObject({
              story: z.union([z.number().min(0).max(10), z.null()]).optional(),
              characters: z.union([z.number().min(0).max(10), z.null()]).optional(),
              depth: z.union([z.number().min(0).max(10), z.null()]).optional(),
              worldBuilding: z.union([z.number().min(0).max(10), z.null()]).optional(),
              originality: z.union([z.number().min(0).max(10), z.null()]).optional(),
              craft: z.union([z.number().min(0).max(10), z.null()]).optional(),
            })
            .optional(),
          media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
          episodes: z
            .array(
              z.strictObject({
                id: z.string().uuid().optional(),
                number: z.number(),
                position: z.number().int().min(0).max(9007199254740991).optional(),
                title: z.union([z.string(), z.null()]).optional(),
                summary: z.string().optional(),
                releaseDate: z.union([z.string(), z.null()]).optional(),
                runtimeMinutes: z
                  .union([z.number().int().min(0).max(9007199254740991), z.null()])
                  .optional(),
                media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
              }),
            )
            .optional(),
        }),
      )
      .optional(),
    awards: z
      .array(
        z.strictObject({
          id: z.string().uuid().optional(),
          ceremonyId: z.union([z.string().uuid(), z.null()]).optional(),
          position: z.number().int().min(0).max(9007199254740991).optional(),
          organization: z.string().min(1),
          category: z.string().min(1),
          year: z.union([z.number().int().min(1900).max(2100), z.null()]).optional(),
          result: z.enum(["winner", "nominee"]),
          installment: z
            .union([
              z.union([z.number().int().min(-9007199254740991).max(9007199254740991), z.string()]),
              z.null(),
            ])
            .optional(),
          isFeatured: z.boolean().optional(),
          sourceUrl: z.union([z.string(), z.null()]).optional(),
          notes: z.union([z.string(), z.null()]).optional(),
        }),
      )
      .optional(),
  }),
  revision: z.string(),
});
export type CatalogSnapshot = z.infer<typeof CatalogSnapshotSchema>;

export const CatalogReadInputSchema = z.strictObject({
  ids: z.array(z.string().uuid()),
});
export type CatalogReadInput = z.infer<typeof CatalogReadInputSchema>;

export const CatalogReadCallSchema = z.strictObject({
  operation: z.enum(["read"]),
  data: CatalogReadInputSchema,
});
export type CatalogReadCall = z.infer<typeof CatalogReadCallSchema>;

export const CatalogReviewInputSchema = z.strictObject({
  json: z.string().max(4000000),
  originals: z.array(
    z.strictObject({
      id: z.string().uuid(),
      revision: z.string().min(64).max(64),
    }),
  ),
});
export type CatalogReviewInput = z.infer<typeof CatalogReviewInputSchema>;

export const CatalogReviewCallSchema = z.strictObject({
  operation: z.enum(["review"]),
  data: CatalogReviewInputSchema,
});
export type CatalogReviewCall = z.infer<typeof CatalogReviewCallSchema>;

export const CatalogSaveInputSchema = z.strictObject({
  ticket: z.string().max(8000000),
});
export type CatalogSaveInput = z.infer<typeof CatalogSaveInputSchema>;

export const CatalogSaveCallSchema = z.strictObject({
  operation: z.enum(["save"]),
  data: CatalogSaveInputSchema,
});
export type CatalogSaveCall = z.infer<typeof CatalogSaveCallSchema>;

export const CatalogCreateInputSchema = z.strictObject({
  json: z.string().max(4000000),
});
export type CatalogCreateInput = z.infer<typeof CatalogCreateInputSchema>;

export const CatalogCreateCallSchema = z.strictObject({
  operation: z.enum(["create"]),
  data: CatalogCreateInputSchema,
});
export type CatalogCreateCall = z.infer<typeof CatalogCreateCallSchema>;

export const CatalogParseInputSchema = z.strictObject({
  json: z.string().max(4000000),
});
export type CatalogParseInput = z.infer<typeof CatalogParseInputSchema>;

export const CatalogParseCallSchema = z.strictObject({
  operation: z.enum(["parse"]),
  data: CatalogParseInputSchema,
});
export type CatalogParseCall = z.infer<typeof CatalogParseCallSchema>;

export const CatalogLinksInputSchema = z.strictObject({
  workId: z.string().uuid(),
  episodeId: z.string().uuid(),
});
export type CatalogLinksInput = z.infer<typeof CatalogLinksInputSchema>;

export const CatalogLinksCallSchema = z.strictObject({
  operation: z.enum(["links"]),
  data: CatalogLinksInputSchema,
});
export type CatalogLinksCall = z.infer<typeof CatalogLinksCallSchema>;

export const CatalogRefsInputSchema = z.strictObject({
  table: z.enum([
    "genres",
    "tones",
    "tags",
    "countries",
    "planets",
    "entities",
    "roles",
    "titles",
    "award_organizations",
    "award_categories",
    "award_ceremonies",
    "media_assets",
  ]),
  search: z.string().max(300),
  offset: z.number().int().min(0).max(1000000).optional(),
  filters: z.record(z.string(), z.json()).optional(),
  sort: z.enum(["default", "newest", "oldest"]).optional(),
});
export type CatalogRefsInput = z.infer<typeof CatalogRefsInputSchema>;

export const CatalogRefsCallSchema = z.strictObject({
  operation: z.enum(["refs"]),
  data: CatalogRefsInputSchema,
});
export type CatalogRefsCall = z.infer<typeof CatalogRefsCallSchema>;

export const CatalogSchemaInputSchema = z.strictObject({});
export type CatalogSchemaInput = z.infer<typeof CatalogSchemaInputSchema>;

export const CatalogSchemaCallSchema = z.strictObject({
  operation: z.enum(["schema"]),
  data: CatalogSchemaInputSchema,
});
export type CatalogSchemaCall = z.infer<typeof CatalogSchemaCallSchema>;

export const CatalogVocabularyInputSchema = z.strictObject({
  tables: z.array(z.enum(["genres", "tones", "tags", "countries", "planets", "roles"])),
});
export type CatalogVocabularyInput = z.infer<typeof CatalogVocabularyInputSchema>;

export const CatalogVocabularyCallSchema = z.strictObject({
  operation: z.enum(["vocabulary"]),
  data: CatalogVocabularyInputSchema,
});
export type CatalogVocabularyCall = z.infer<typeof CatalogVocabularyCallSchema>;

export const CatalogMediaInputSchema = z.strictObject({
  path: z.string().max(1000),
});
export type CatalogMediaInput = z.infer<typeof CatalogMediaInputSchema>;

export const CatalogMediaCallSchema = z.strictObject({
  operation: z.enum(["media"]),
  data: CatalogMediaInputSchema,
});
export type CatalogMediaCall = z.infer<typeof CatalogMediaCallSchema>;

export const CatalogSearchInputSchema = z.strictObject({
  title: z.string().min(1).max(200),
  seriesTitle: z.string().min(1).max(200).optional(),
  year: z.number().int().min(1850).max(2100).optional(),
  kind: z
    .enum(["animated-movie", "animated-series", "live-action-movie", "live-action-series"])
    .optional(),
  role: z.enum(["poster", "banner", "logo"]),
  tmdbId: z.number().int().max(9007199254740991).optional(),
  anilistId: z.number().int().max(9007199254740991).optional(),
  season: z.number().int().min(0).max(9007199254740991).optional(),
});
export type CatalogSearchInput = z.infer<typeof CatalogSearchInputSchema>;

export const CatalogSearchCallSchema = z.strictObject({
  operation: z.enum(["search"]),
  data: CatalogSearchInputSchema,
});
export type CatalogSearchCall = z.infer<typeof CatalogSearchCallSchema>;

export const CatalogSeasonInputSchema = z.strictObject({
  tmdbId: z.number().int().max(9007199254740991),
  season: z.number().int().min(0).max(9007199254740991),
  groupId: z.string().optional(),
});
export type CatalogSeasonInput = z.infer<typeof CatalogSeasonInputSchema>;

export const CatalogSeasonCallSchema = z.strictObject({
  operation: z.enum(["season"]),
  data: CatalogSeasonInputSchema,
});
export type CatalogSeasonCall = z.infer<typeof CatalogSeasonCallSchema>;

export const CatalogIngestInputSchema = z.strictObject({
  url: z.string(),
  role: z.enum(["poster", "banner", "logo", "profile", "still"]),
  ownerName: z.string().min(1).max(200),
});
export type CatalogIngestInput = z.infer<typeof CatalogIngestInputSchema>;

export const CatalogIngestCallSchema = z.strictObject({
  operation: z.enum(["ingest"]),
  data: CatalogIngestInputSchema,
});
export type CatalogIngestCall = z.infer<typeof CatalogIngestCallSchema>;

export const CatalogUploadInputSchema = z.strictObject({
  dataUrl: z.string().max(14000000),
  fileName: z.string().min(1).max(250),
  role: z.enum(["poster", "banner", "logo", "profile", "still"]),
  ownerName: z.string().min(1).max(200),
});
export type CatalogUploadInput = z.infer<typeof CatalogUploadInputSchema>;

export const CatalogUploadCallSchema = z.strictObject({
  operation: z.enum(["upload"]),
  data: CatalogUploadInputSchema,
});
export type CatalogUploadCall = z.infer<typeof CatalogUploadCallSchema>;

export const CatalogPreviewInputSchema = z.strictObject({
  url: z.string(),
});
export type CatalogPreviewInput = z.infer<typeof CatalogPreviewInputSchema>;

export const CatalogPreviewCallSchema = z.strictObject({
  operation: z.enum(["preview"]),
  data: CatalogPreviewInputSchema,
});
export type CatalogPreviewCall = z.infer<typeof CatalogPreviewCallSchema>;

export const CatalogReadResultSchema = z.array(
  z.strictObject({
    document: z.strictObject({
      id: z.string().uuid().optional(),
      canonicalTitle: z.string().min(1),
      sortTitle: z.string().optional(),
      titleAr: z.union([z.string(), z.null()]).optional(),
      summary: z.string().optional(),
      contentWarnings: z.union([z.string(), z.null()]).optional(),
      analysisNotes: z.union([z.string(), z.null()]).optional(),
      curatorNotes: z.string().optional(),
      releaseYear: z.union([z.number().int().min(1800).max(2200), z.null()]).optional(),
      format: z.enum(["animated", "live-action"]).optional(),
      isPrivate: z.boolean().optional(),
      workflowStatus: z
        .enum(["draft", "in_review", "approved", "published", "archived"])
        .optional(),
      playbackPolicy: z.enum(["torrents-allowed", "files-only"]).optional(),
      languages: z.array(z.string()).optional(),
      dubLanguages: z.array(z.string()).optional(),
      dubbingNotes: z.string().max(20000).optional(),
      trailers: z
        .array(
          z.strictObject({
            id: z.string().uuid().optional(),
            youtubeVideoId: z.string(),
            title: z.string().max(300).optional(),
            language: z.union([z.string(), z.null()]).optional(),
            isPrimary: z.boolean().optional(),
            position: z.number().int().min(0).max(9007199254740991).optional(),
          }),
        )
        .optional(),
      qualityScore: z.number().int().min(0).max(9007199254740991).optional(),
      audience: z.enum(["general", "teen", "young-adult", "adult"]).optional(),
      age: z.enum(["all", "7+", "10+", "13+", "16+", "18+"]).optional(),
      sexualityRisk: z.enum(["none", "low", "medium", "high"]).optional(),
      behavioralRisk: z.enum(["none", "low", "medium", "high"]).optional(),
      theologyRisk: z.enum(["none", "low", "medium", "high"]).optional(),
      tmdbId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
      imdbId: z.union([z.string(), z.null()]).optional(),
      anilistId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
      malId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
      aliases: z.array(z.string().min(1)).optional(),
      trivia: z.array(z.string().min(1)).optional(),
      genres: z.array(z.string().min(1)).optional(),
      tones: z.array(z.string().min(1)).optional(),
      tags: z.array(z.string().min(1)).optional(),
      countries: z.array(z.string().min(1)).optional(),
      planets: z.array(z.string().min(1)).optional(),
      credits: z
        .array(
          z.strictObject({
            entity: z.string().min(1),
            role: z.string().min(1),
            isPrimary: z.boolean().optional(),
            position: z.number().int().min(0).max(9007199254740991).optional(),
            languages: z.array(z.string()).optional(),
          }),
        )
        .optional(),
      externalIds: z
        .array(
          z.strictObject({
            provider: z.string().min(1),
            externalId: z.string().min(1),
            url: z.union([z.string(), z.null()]).optional(),
          }),
        )
        .optional(),
      relations: z
        .array(
          z.strictObject({
            target: z.string().min(1),
            kind: z.enum([
              "sequel",
              "adaptation",
              "spin-off",
              "side-story",
              "compilation",
              "alternative",
              "related",
            ]),
            notes: z.string().optional(),
          }),
        )
        .optional(),
      media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
      installments: z
        .array(
          z.strictObject({
            id: z.string().uuid().optional(),
            kind: z.enum(["season", "movie", "special"]).optional(),
            position: z.number().int().min(0).max(9007199254740991).optional(),
            title: z.string().min(1),
            languages: z.union([z.array(z.string()), z.null()]).optional(),
            summary: z.string().optional(),
            status: z.enum(["announced", "airing", "completed", "unknown"]).optional(),
            releaseDate: z.union([z.string(), z.null()]).optional(),
            runtimeMinutes: z
              .union([z.number().int().min(0).max(9007199254740991), z.null()])
              .optional(),
            audienceOverride: z.union([z.string(), z.null()]).optional(),
            ageOverride: z.union([z.string(), z.null()]).optional(),
            sexualityRiskOverride: z.union([z.string(), z.null()]).optional(),
            behavioralRiskOverride: z.union([z.string(), z.null()]).optional(),
            theologyRiskOverride: z.union([z.string(), z.null()]).optional(),
            tmdbId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
            imdbId: z.union([z.string(), z.null()]).optional(),
            anilistId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
            malId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
            score: z
              .strictObject({
                story: z.union([z.number().min(0).max(10), z.null()]).optional(),
                characters: z.union([z.number().min(0).max(10), z.null()]).optional(),
                depth: z.union([z.number().min(0).max(10), z.null()]).optional(),
                worldBuilding: z.union([z.number().min(0).max(10), z.null()]).optional(),
                originality: z.union([z.number().min(0).max(10), z.null()]).optional(),
                craft: z.union([z.number().min(0).max(10), z.null()]).optional(),
              })
              .optional(),
            media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
            episodes: z
              .array(
                z.strictObject({
                  id: z.string().uuid().optional(),
                  number: z.number(),
                  position: z.number().int().min(0).max(9007199254740991).optional(),
                  title: z.union([z.string(), z.null()]).optional(),
                  summary: z.string().optional(),
                  releaseDate: z.union([z.string(), z.null()]).optional(),
                  runtimeMinutes: z
                    .union([z.number().int().min(0).max(9007199254740991), z.null()])
                    .optional(),
                  media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
                }),
              )
              .optional(),
          }),
        )
        .optional(),
      awards: z
        .array(
          z.strictObject({
            id: z.string().uuid().optional(),
            ceremonyId: z.union([z.string().uuid(), z.null()]).optional(),
            position: z.number().int().min(0).max(9007199254740991).optional(),
            organization: z.string().min(1),
            category: z.string().min(1),
            year: z.union([z.number().int().min(1900).max(2100), z.null()]).optional(),
            result: z.enum(["winner", "nominee"]),
            installment: z
              .union([
                z.union([
                  z.number().int().min(-9007199254740991).max(9007199254740991),
                  z.string(),
                ]),
                z.null(),
              ])
              .optional(),
            isFeatured: z.boolean().optional(),
            sourceUrl: z.union([z.string(), z.null()]).optional(),
            notes: z.union([z.string(), z.null()]).optional(),
          }),
        )
        .optional(),
    }),
    revision: z.string(),
  }),
);
export type CatalogReadResult = z.infer<typeof CatalogReadResultSchema>;

export const CatalogReviewResultSchema = z.strictObject({
  ticket: z.string(),
  expiresAt: z.number(),
  records: z.array(
    z.strictObject({
      id: z.string(),
      name: z.string(),
      changes: z.array(
        z.strictObject({
          path: z.string(),
          before: z.union([z.json(), z.null()]),
          after: z.union([z.json(), z.null()]),
        }),
      ),
    }),
  ),
});
export type CatalogReviewResult = z.infer<typeof CatalogReviewResultSchema>;

export const CatalogSaveResultSchema = z.strictObject({
  saved: z.number(),
  createdId: z.union([z.string(), z.null()]),
});
export type CatalogSaveResult = z.infer<typeof CatalogSaveResultSchema>;

export const CatalogCreateResultSchema = z.strictObject({
  ticket: z.string(),
  expiresAt: z.number(),
  records: z.array(
    z.strictObject({
      id: z.string(),
      name: z.string(),
      changes: z.array(
        z.strictObject({
          path: z.string(),
          before: z.union([z.json(), z.null()]),
          after: z.union([z.json(), z.null()]),
        }),
      ),
    }),
  ),
});
export type CatalogCreateResult = z.infer<typeof CatalogCreateResultSchema>;

export const CatalogParseResultSchema = z.strictObject({
  id: z.string().uuid().optional(),
  canonicalTitle: z.string().min(1),
  sortTitle: z.string().optional(),
  titleAr: z.union([z.string(), z.null()]).optional(),
  summary: z.string().optional(),
  contentWarnings: z.union([z.string(), z.null()]).optional(),
  analysisNotes: z.union([z.string(), z.null()]).optional(),
  curatorNotes: z.string().optional(),
  releaseYear: z.union([z.number().int().min(1800).max(2200), z.null()]).optional(),
  format: z.enum(["animated", "live-action"]).optional(),
  isPrivate: z.boolean().optional(),
  workflowStatus: z.enum(["draft", "in_review", "approved", "published", "archived"]).optional(),
  playbackPolicy: z.enum(["torrents-allowed", "files-only"]).optional(),
  languages: z.array(z.string()).optional(),
  dubLanguages: z.array(z.string()).optional(),
  dubbingNotes: z.string().max(20000).optional(),
  trailers: z
    .array(
      z.strictObject({
        id: z.string().uuid().optional(),
        youtubeVideoId: z.string(),
        title: z.string().max(300).optional(),
        language: z.union([z.string(), z.null()]).optional(),
        isPrimary: z.boolean().optional(),
        position: z.number().int().min(0).max(9007199254740991).optional(),
      }),
    )
    .optional(),
  qualityScore: z.number().int().min(0).max(9007199254740991).optional(),
  audience: z.enum(["general", "teen", "young-adult", "adult"]).optional(),
  age: z.enum(["all", "7+", "10+", "13+", "16+", "18+"]).optional(),
  sexualityRisk: z.enum(["none", "low", "medium", "high"]).optional(),
  behavioralRisk: z.enum(["none", "low", "medium", "high"]).optional(),
  theologyRisk: z.enum(["none", "low", "medium", "high"]).optional(),
  tmdbId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
  imdbId: z.union([z.string(), z.null()]).optional(),
  anilistId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
  malId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
  aliases: z.array(z.string().min(1)).optional(),
  trivia: z.array(z.string().min(1)).optional(),
  genres: z.array(z.string().min(1)).optional(),
  tones: z.array(z.string().min(1)).optional(),
  tags: z.array(z.string().min(1)).optional(),
  countries: z.array(z.string().min(1)).optional(),
  planets: z.array(z.string().min(1)).optional(),
  credits: z
    .array(
      z.strictObject({
        entity: z.string().min(1),
        role: z.string().min(1),
        isPrimary: z.boolean().optional(),
        position: z.number().int().min(0).max(9007199254740991).optional(),
        languages: z.array(z.string()).optional(),
      }),
    )
    .optional(),
  externalIds: z
    .array(
      z.strictObject({
        provider: z.string().min(1),
        externalId: z.string().min(1),
        url: z.union([z.string(), z.null()]).optional(),
      }),
    )
    .optional(),
  relations: z
    .array(
      z.strictObject({
        target: z.string().min(1),
        kind: z.enum([
          "sequel",
          "adaptation",
          "spin-off",
          "side-story",
          "compilation",
          "alternative",
          "related",
        ]),
        notes: z.string().optional(),
      }),
    )
    .optional(),
  media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
  installments: z
    .array(
      z.strictObject({
        id: z.string().uuid().optional(),
        kind: z.enum(["season", "movie", "special"]).optional(),
        position: z.number().int().min(0).max(9007199254740991).optional(),
        title: z.string().min(1),
        languages: z.union([z.array(z.string()), z.null()]).optional(),
        summary: z.string().optional(),
        status: z.enum(["announced", "airing", "completed", "unknown"]).optional(),
        releaseDate: z.union([z.string(), z.null()]).optional(),
        runtimeMinutes: z
          .union([z.number().int().min(0).max(9007199254740991), z.null()])
          .optional(),
        audienceOverride: z.union([z.string(), z.null()]).optional(),
        ageOverride: z.union([z.string(), z.null()]).optional(),
        sexualityRiskOverride: z.union([z.string(), z.null()]).optional(),
        behavioralRiskOverride: z.union([z.string(), z.null()]).optional(),
        theologyRiskOverride: z.union([z.string(), z.null()]).optional(),
        tmdbId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
        imdbId: z.union([z.string(), z.null()]).optional(),
        anilistId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
        malId: z.union([z.number().int().max(9007199254740991), z.null()]).optional(),
        score: z
          .strictObject({
            story: z.union([z.number().min(0).max(10), z.null()]).optional(),
            characters: z.union([z.number().min(0).max(10), z.null()]).optional(),
            depth: z.union([z.number().min(0).max(10), z.null()]).optional(),
            worldBuilding: z.union([z.number().min(0).max(10), z.null()]).optional(),
            originality: z.union([z.number().min(0).max(10), z.null()]).optional(),
            craft: z.union([z.number().min(0).max(10), z.null()]).optional(),
          })
          .optional(),
        media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
        episodes: z
          .array(
            z.strictObject({
              id: z.string().uuid().optional(),
              number: z.number(),
              position: z.number().int().min(0).max(9007199254740991).optional(),
              title: z.union([z.string(), z.null()]).optional(),
              summary: z.string().optional(),
              releaseDate: z.union([z.string(), z.null()]).optional(),
              runtimeMinutes: z
                .union([z.number().int().min(0).max(9007199254740991), z.null()])
                .optional(),
              media: z.record(z.string(), z.union([z.string(), z.null()])).optional(),
            }),
          )
          .optional(),
      }),
    )
    .optional(),
  awards: z
    .array(
      z.strictObject({
        id: z.string().uuid().optional(),
        ceremonyId: z.union([z.string().uuid(), z.null()]).optional(),
        position: z.number().int().min(0).max(9007199254740991).optional(),
        organization: z.string().min(1),
        category: z.string().min(1),
        year: z.union([z.number().int().min(1900).max(2100), z.null()]).optional(),
        result: z.enum(["winner", "nominee"]),
        installment: z
          .union([
            z.union([z.number().int().min(-9007199254740991).max(9007199254740991), z.string()]),
            z.null(),
          ])
          .optional(),
        isFeatured: z.boolean().optional(),
        sourceUrl: z.union([z.string(), z.null()]).optional(),
        notes: z.union([z.string(), z.null()]).optional(),
      }),
    )
    .optional(),
});
export type CatalogParseResult = z.infer<typeof CatalogParseResultSchema>;

export const CatalogLinksResultSchema = z.array(
  z.strictObject({
    table: z.string(),
    count: z.number(),
  }),
);
export type CatalogLinksResult = z.infer<typeof CatalogLinksResultSchema>;

export const CatalogRefsResultSchema = z.strictObject({
  rows: z.array(z.record(z.string(), z.json())),
  offset: z.number(),
  total: z.number(),
});
export type CatalogRefsResult = z.infer<typeof CatalogRefsResultSchema>;

export const CatalogSchemaResultSchema = z.array(
  z.strictObject({
    name: z.string(),
    writable: z.boolean(),
    columns: z.array(
      z.strictObject({
        name: z.string(),
        data_type: z.string(),
        nullable: z.boolean(),
        primary: z.boolean(),
        generated: z.boolean(),
        default_value: z.union([z.string(), z.null()]),
        enum_values: z.array(z.string()),
      }),
    ),
  }),
);
export type CatalogSchemaResult = z.infer<typeof CatalogSchemaResultSchema>;

export const CatalogVocabularyResultSchema = z.array(
  z.strictObject({
    table: z.string(),
    options: z.array(
      z.strictObject({
        value: z.string(),
        label: z.string(),
      }),
    ),
  }),
);
export type CatalogVocabularyResult = z.infer<typeof CatalogVocabularyResultSchema>;

export const CatalogMediaResultSchema = z.strictObject({
  id: z.string().uuid(),
});
export type CatalogMediaResult = z.infer<typeof CatalogMediaResultSchema>;

export const CatalogSearchResultSchema = z.strictObject({
  candidates: z.array(
    z.strictObject({
      provider: z.enum(["tmdb", "anilist", "fanart"]),
      externalId: z.string().min(1),
      role: z.enum(["poster", "banner", "logo"]),
      previewUrl: z.string(),
      downloadUrl: z.string(),
      width: z.union([z.number().int().max(9007199254740991), z.null()]),
      height: z.union([z.number().int().max(9007199254740991), z.null()]),
      language: z.union([z.string(), z.null()]),
      matchLabel: z.string(),
    }),
  ),
  warnings: z.array(z.string()),
});
export type CatalogSearchResult = z.infer<typeof CatalogSearchResultSchema>;

export const CatalogSeasonResultSchema = z.union([
  z.array(
    z.strictObject({
      number: z.number(),
      title: z.union([z.string(), z.null()]),
      summary: z.string(),
      releaseDate: z.union([z.string(), z.null()]),
      runtimeMinutes: z.union([z.number(), z.null()]),
      stillUrl: z.union([z.string(), z.null()]),
      sourceSeason: z.number().int().min(0).max(9007199254740991).optional(),
      sourceEpisode: z.number().int().min(0).max(9007199254740991).optional(),
      sourceLabel: z.string().optional(),
    }),
  ),
  z.null(),
]);
export type CatalogSeasonResult = z.infer<typeof CatalogSeasonResultSchema>;

export const CatalogIngestResultSchema = z.strictObject({
  id: z.string().uuid(),
  path: z.string(),
});
export type CatalogIngestResult = z.infer<typeof CatalogIngestResultSchema>;

export const CatalogUploadResultSchema = z.strictObject({
  id: z.string().uuid(),
  path: z.string(),
});
export type CatalogUploadResult = z.infer<typeof CatalogUploadResultSchema>;

export const CatalogPreviewResultSchema = z.strictObject({
  dataUrl: z.string(),
});
export type CatalogPreviewResult = z.infer<typeof CatalogPreviewResultSchema>;

export const CatalogContextEntityDraftSchema = z.strictObject({
  urls: z
    .array(
      z.strictObject({
        label: z.string().min(1).max(100),
        url: z.string().max(2000),
      }),
    )
    .optional(),
  relations: z
    .array(
      z.strictObject({
        id: z.union([z.string().uuid(), z.null()]),
        entityId: z.string().uuid(),
        entityName: z.string().min(1).max(300),
        direction: z.enum(["outgoing", "incoming"]),
        relationType: z.string().min(1).max(100),
        occurredOn: z.union([z.iso.date(), z.null()]),
        description: z.string().max(20000),
      }),
    )
    .optional(),
  name: z.string().min(1).max(300),
  sortName: z.string().min(1).max(300),
  description: z.string().max(20000),
  aliases: z.array(
    z.strictObject({
      id: z.union([z.string().uuid(), z.null()]),
      alias: z.string().min(1).max(300),
      language: z.union([z.string().max(30), z.null()]),
    }),
  ),
  profileAssetId: z.union([z.string().uuid(), z.null()]),
  credits: z.array(
    z.strictObject({
      workId: z.string().uuid(),
      workTitle: z.string(),
      roleId: z.string().uuid(),
      roleName: z.string(),
      roleLabel: z.string(),
      position: z.number().int().min(0).max(1000000),
      isPrimary: z.boolean(),
      languages: z.array(z.string()).optional(),
    }),
  ),
  translations: z
    .array(
      z.strictObject({
        language: z.string().min(2).max(35),
        name: z.string().max(300),
        description: z.string().max(20000),
      }),
    )
    .optional(),
  birthDate: z.union([z.iso.date(), z.null()]).optional(),
  deathDate: z.union([z.iso.date(), z.null()]).optional(),
  birthPlace: z.union([z.string().max(300), z.null()]).optional(),
  foundedOn: z.union([z.iso.date(), z.null()]).optional(),
  country: z.union([z.string().max(100), z.null()]).optional(),
});
export type CatalogContextEntityDraft = z.infer<typeof CatalogContextEntityDraftSchema>;

export const CatalogContextPlanetDraftSchema = z.strictObject({
  slug: z.string(),
  name: z.string().min(1).max(300),
  englishName: z.union([z.string().max(300), z.null()]),
  icon: z.string().min(1).max(64),
  description: z.string().max(20000),
  primaryColor: z.string(),
  secondaryColor: z.string(),
  displayOrder: z.number().int().min(0).max(1000000),
  active: z.boolean(),
  translations: z
    .array(
      z.strictObject({
        language: z.string().min(2).max(35),
        name: z.string().max(300),
        description: z.string().max(20000),
      }),
    )
    .optional(),
});
export type CatalogContextPlanetDraft = z.infer<typeof CatalogContextPlanetDraftSchema>;

export const CatalogContextEntityResultSchema = z.strictObject({
  revision: z.string().min(64).max(64),
  draft: CatalogContextEntityDraftSchema,
  fallbackImage: z.union([z.string().uuid(), z.null()]),
});
export type CatalogContextEntityResult = z.infer<typeof CatalogContextEntityResultSchema>;

export const CatalogContextPlanetResultSchema = z.strictObject({
  revision: z.string().min(64).max(64),
  draft: CatalogContextPlanetDraftSchema,
  fallbackImage: z.union([z.string().uuid(), z.null()]),
});
export type CatalogContextPlanetResult = z.infer<typeof CatalogContextPlanetResultSchema>;

export const CatalogContextEntityOptionsResultSchema = z.strictObject({
  items: z.array(
    z.strictObject({
      id: z.string().uuid(),
      title: z.string(),
      titleAr: z.union([z.string(), z.null()]),
      posterId: z.string().uuid().nullable(),
      year: z.number().int().nullable(),
    }),
  ),
  roles: z.array(
    z.strictObject({
      id: z.string().uuid(),
      name: z.string(),
      label: z.string(),
      active: z.boolean(),
    }),
  ),
  hasNext: z.boolean(),
});
export type CatalogContextEntityOptionsResult = z.infer<
  typeof CatalogContextEntityOptionsResultSchema
>;

export const CatalogContextPlanetWorksResultSchema = z.strictObject({
  items: z.array(
    z.strictObject({
      id: z.string().uuid(),
      title: z.string(),
      englishTitle: z.string(),
      year: z.union([z.number(), z.null()]),
      posterId: z.union([z.string().uuid(), z.null()]),
      memberships: z.array(
        z.strictObject({
          id: z.string().uuid(),
          name: z.string(),
          icon: z.string(),
          rank: z.union([z.number().int().min(-9007199254740991).max(9007199254740991), z.null()]),
          active: z.boolean(),
        }),
      ),
      revision: z.string().min(64).max(64),
    }),
  ),
  hasNext: z.boolean(),
  planets: z.array(
    z.strictObject({
      id: z.string().uuid(),
      name: z.string(),
      active: z.boolean(),
    }),
  ),
});
export type CatalogContextPlanetWorksResult = z.infer<typeof CatalogContextPlanetWorksResultSchema>;

export const CatalogContextEntityDetailInputSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["person", "organization"]),
});
export type CatalogContextEntityDetailInput = z.infer<typeof CatalogContextEntityDetailInputSchema>;

export const CatalogContextEntityDetailCallSchema = z.strictObject({
  operation: z.enum(["entityContextDetail"]),
  data: CatalogContextEntityDetailInputSchema,
});
export type CatalogContextEntityDetailCall = z.infer<typeof CatalogContextEntityDetailCallSchema>;

export const CatalogContextEntitySaveInputSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["person", "organization"]),
  revision: z.string().min(64).max(64),
  draft: CatalogContextEntityDraftSchema,
});
export type CatalogContextEntitySaveInput = z.infer<typeof CatalogContextEntitySaveInputSchema>;

export const CatalogContextEntitySaveCallSchema = z.strictObject({
  operation: z.enum(["entityContextSave"]),
  data: CatalogContextEntitySaveInputSchema,
});
export type CatalogContextEntitySaveCall = z.infer<typeof CatalogContextEntitySaveCallSchema>;

export const CatalogContextEntityOptionsInputSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["person", "organization"]),
  q: z.string().max(200),
  page: z.number().int().min(1).max(100000),
});
export type CatalogContextEntityOptionsInput = z.infer<
  typeof CatalogContextEntityOptionsInputSchema
>;

export const CatalogContextEntityOptionsCallSchema = z.strictObject({
  operation: z.enum(["entityContextOptions"]),
  data: CatalogContextEntityOptionsInputSchema,
});
export type CatalogContextEntityOptionsCall = z.infer<typeof CatalogContextEntityOptionsCallSchema>;

export const CatalogContextImagesInputSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["person", "organization", "planet"]),
  q: z.string().min(1).max(200),
  role: z.enum(["logo", "profile", "banner"]),
});
export type CatalogContextImagesInput = z.infer<typeof CatalogContextImagesInputSchema>;

export const CatalogContextImagesCallSchema = z.strictObject({
  operation: z.enum(["entityContextImages"]),
  data: CatalogContextImagesInputSchema,
});
export type CatalogContextImagesCall = z.infer<typeof CatalogContextImagesCallSchema>;

export const CatalogContextPlanetDetailInputSchema = z.strictObject({
  id: z.string().uuid(),
});
export type CatalogContextPlanetDetailInput = z.infer<typeof CatalogContextPlanetDetailInputSchema>;

export const CatalogContextPlanetDetailCallSchema = z.strictObject({
  operation: z.enum(["planetContextDetail"]),
  data: CatalogContextPlanetDetailInputSchema,
});
export type CatalogContextPlanetDetailCall = z.infer<typeof CatalogContextPlanetDetailCallSchema>;

export const CatalogContextPlanetSaveInputSchema = z.strictObject({
  id: z.string().uuid(),
  revision: z.string().min(64).max(64),
  draft: CatalogContextPlanetDraftSchema,
  membership: z
    .array(
      z.strictObject({
        id: z.string().uuid(),
        revision: z.string().min(64).max(64),
        destination: z.union([z.string().uuid(), z.null()]),
      }),
    )
    .optional(),
});
export type CatalogContextPlanetSaveInput = z.infer<typeof CatalogContextPlanetSaveInputSchema>;

export const CatalogContextPlanetSaveCallSchema = z.strictObject({
  operation: z.enum(["planetContextSave"]),
  data: CatalogContextPlanetSaveInputSchema,
});
export type CatalogContextPlanetSaveCall = z.infer<typeof CatalogContextPlanetSaveCallSchema>;

export const CatalogContextPlanetWorksInputSchema = z.strictObject({
  id: z.string().uuid(),
  q: z.string().max(200),
  page: z.number().int().min(1).max(100000),
  members: z.boolean().optional(),
  source: z.string().max(36).nullable().optional(),
});
export type CatalogContextPlanetWorksInput = z.infer<typeof CatalogContextPlanetWorksInputSchema>;

export const CatalogContextPlanetWorksCallSchema = z.strictObject({
  operation: z.enum(["planetContextWorks"]),
  data: CatalogContextPlanetWorksInputSchema,
});
export type CatalogContextPlanetWorksCall = z.infer<typeof CatalogContextPlanetWorksCallSchema>;

export const CatalogAwardListInputSchema = z.strictObject({
  table: z.enum([
    "award_organizations",
    "award_categories",
    "award_ceremonies",
    "award_recognitions",
  ]),
  organization: z.union([z.string().uuid(), z.null()]),
  q: z.string().max(300),
  page: z.number().int().min(1).max(100000),
  result: z.enum(["all", "winner", "nominee"]),
  category: z.union([z.string().uuid(), z.null()]).optional(),
  ceremony: z.union([z.string().uuid(), z.null()]).optional(),
  year: z.union([z.number().int().min(1900).max(2100), z.null()]).optional(),
  featured: z.boolean().optional(),
  source: z.enum(["all", "documented", "missing"]).optional(),
  sort: z.enum(["newest", "oldest", "work"]).optional(),
});
export type CatalogAwardListInput = z.infer<typeof CatalogAwardListInputSchema>;

export const CatalogAwardListCallSchema = z.strictObject({
  operation: z.enum(["awardList"]),
  data: CatalogAwardListInputSchema,
});
export type CatalogAwardListCall = z.infer<typeof CatalogAwardListCallSchema>;

export const CatalogAwardDetailInputSchema = z.strictObject({
  table: z.enum(["award_organizations", "award_categories", "award_ceremonies"]),
  id: z.string().uuid(),
});
export type CatalogAwardDetailInput = z.infer<typeof CatalogAwardDetailInputSchema>;

export const CatalogAwardDetailCallSchema = z.strictObject({
  operation: z.enum(["awardDetail"]),
  data: CatalogAwardDetailInputSchema,
});
export type CatalogAwardDetailCall = z.infer<typeof CatalogAwardDetailCallSchema>;

export const CatalogAwardSaveInputSchema = z.strictObject({
  table: z.enum(["award_organizations", "award_categories", "award_ceremonies"]),
  id: z.union([z.string().uuid(), z.null()]),
  revision: z.union([z.string().min(64).max(64), z.null()]),
  draft: z.record(z.string(), z.json()),
});
export type CatalogAwardSaveInput = z.infer<typeof CatalogAwardSaveInputSchema>;

export const CatalogAwardSaveCallSchema = z.strictObject({
  operation: z.enum(["awardSave"]),
  data: CatalogAwardSaveInputSchema,
});
export type CatalogAwardSaveCall = z.infer<typeof CatalogAwardSaveCallSchema>;

export const CatalogAwardDeleteInputSchema = z.strictObject({
  table: z.enum(["award_organizations", "award_categories", "award_ceremonies"]),
  id: z.string().uuid(),
  revision: z.string().min(64).max(64),
  confirmation: z.string().max(100),
});
export type CatalogAwardDeleteInput = z.infer<typeof CatalogAwardDeleteInputSchema>;

export const CatalogAwardDeleteCallSchema = z.strictObject({
  operation: z.enum(["awardDelete"]),
  data: CatalogAwardDeleteInputSchema,
});
export type CatalogAwardDeleteCall = z.infer<typeof CatalogAwardDeleteCallSchema>;

export const CatalogPlanetDetailInputSchema = z.strictObject({
  id: z.string().uuid(),
});
export type CatalogPlanetDetailInput = z.infer<typeof CatalogPlanetDetailInputSchema>;

export const CatalogPlanetDetailCallSchema = z.strictObject({
  operation: z.enum(["planetDetail"]),
  data: CatalogPlanetDetailInputSchema,
});
export type CatalogPlanetDetailCall = z.infer<typeof CatalogPlanetDetailCallSchema>;

export const CatalogPlanetSaveInputSchema = z.strictObject({
  id: z.union([z.string().uuid(), z.null()]),
  revision: z.union([z.string().min(64).max(64), z.null()]),
  draft: z.strictObject({
    slug: z.string(),
    name: z.string().min(1).max(300),
    englishName: z.union([z.string().max(300), z.null()]),
    icon: z.string().min(1).max(64),
    description: z.string().max(20000),
    primaryColor: z.string(),
    secondaryColor: z.string(),
    displayOrder: z.number().int().min(0).max(1000000),
    active: z.boolean(),
  }),
});
export type CatalogPlanetSaveInput = z.infer<typeof CatalogPlanetSaveInputSchema>;

export const CatalogPlanetSaveCallSchema = z.strictObject({
  operation: z.enum(["planetSave"]),
  data: CatalogPlanetSaveInputSchema,
});
export type CatalogPlanetSaveCall = z.infer<typeof CatalogPlanetSaveCallSchema>;

export const CatalogPlanetDeleteInputSchema = z.strictObject({
  id: z.string().uuid(),
  revision: z.string().min(64).max(64),
  confirmation: z.string().max(80),
});
export type CatalogPlanetDeleteInput = z.infer<typeof CatalogPlanetDeleteInputSchema>;

export const CatalogPlanetDeleteCallSchema = z.strictObject({
  operation: z.enum(["planetDelete"]),
  data: CatalogPlanetDeleteInputSchema,
});
export type CatalogPlanetDeleteCall = z.infer<typeof CatalogPlanetDeleteCallSchema>;

export const CatalogPlanetOptionsInputSchema = z.strictObject({});
export type CatalogPlanetOptionsInput = z.infer<typeof CatalogPlanetOptionsInputSchema>;

export const CatalogPlanetOptionsCallSchema = z.strictObject({
  operation: z.enum(["planetOptions"]),
  data: CatalogPlanetOptionsInputSchema,
});
export type CatalogPlanetOptionsCall = z.infer<typeof CatalogPlanetOptionsCallSchema>;

export const CatalogPlanetWorksInputSchema = z.strictObject({
  source: z.union([z.string().uuid(), z.null()]),
  q: z.string().max(300).optional(),
  page: z.number().int().min(1).max(100000).optional(),
});
export type CatalogPlanetWorksInput = z.infer<typeof CatalogPlanetWorksInputSchema>;

export const CatalogPlanetWorksCallSchema = z.strictObject({
  operation: z.enum(["planetWorks"]),
  data: CatalogPlanetWorksInputSchema,
});
export type CatalogPlanetWorksCall = z.infer<typeof CatalogPlanetWorksCallSchema>;

export const CatalogPlanetMoveInputSchema = z.strictObject({
  source: z.union([z.string().uuid(), z.null()]),
  destination: z.union([z.string().uuid(), z.null()]),
  records: z.array(
    z.strictObject({
      id: z.string().uuid(),
      revision: z.string().min(64).max(64),
    }),
  ),
});
export type CatalogPlanetMoveInput = z.infer<typeof CatalogPlanetMoveInputSchema>;

export const CatalogPlanetMoveCallSchema = z.strictObject({
  operation: z.enum(["planetMove"]),
  data: CatalogPlanetMoveInputSchema,
});
export type CatalogPlanetMoveCall = z.infer<typeof CatalogPlanetMoveCallSchema>;

export const CatalogEntityOptionsInputSchema = z.strictObject({
  kind: z.enum(["person", "organization"]),
});
export type CatalogEntityOptionsInput = z.infer<typeof CatalogEntityOptionsInputSchema>;

export const CatalogEntityOptionsCallSchema = z.strictObject({
  operation: z.enum(["entityOptions"]),
  data: CatalogEntityOptionsInputSchema,
});
export type CatalogEntityOptionsCall = z.infer<typeof CatalogEntityOptionsCallSchema>;

export const CatalogEntityRoleCreateInputSchema = z.strictObject({
  kind: z.enum(["person", "organization"]),
  slug: z.string(),
  name: z.string().min(1).max(300),
  label: z.string().max(300),
});
export type CatalogEntityRoleCreateInput = z.infer<typeof CatalogEntityRoleCreateInputSchema>;

export const CatalogEntityRoleCreateCallSchema = z.strictObject({
  operation: z.enum(["entityRoleCreate"]),
  data: CatalogEntityRoleCreateInputSchema,
});
export type CatalogEntityRoleCreateCall = z.infer<typeof CatalogEntityRoleCreateCallSchema>;

export const CatalogEntityDeletePreviewInputSchema = z.strictObject({
  kind: z.enum(["person", "organization"]),
  ids: z.array(z.string().uuid()),
});
export type CatalogEntityDeletePreviewInput = z.infer<typeof CatalogEntityDeletePreviewInputSchema>;

export const CatalogEntityDeletePreviewCallSchema = z.strictObject({
  operation: z.enum(["entityDeletePreview"]),
  data: CatalogEntityDeletePreviewInputSchema,
});
export type CatalogEntityDeletePreviewCall = z.infer<typeof CatalogEntityDeletePreviewCallSchema>;

export const CatalogEntityBulkDeleteInputSchema = z.strictObject({
  kind: z.enum(["person", "organization"]),
  records: z.array(
    z.strictObject({
      id: z.string().uuid(),
      revision: z.string().min(64).max(64),
    }),
  ),
  removeCredits: z.boolean(),
});
export type CatalogEntityBulkDeleteInput = z.infer<typeof CatalogEntityBulkDeleteInputSchema>;

export const CatalogEntityBulkDeleteCallSchema = z.strictObject({
  operation: z.enum(["entityBulkDelete"]),
  data: CatalogEntityBulkDeleteInputSchema,
});
export type CatalogEntityBulkDeleteCall = z.infer<typeof CatalogEntityBulkDeleteCallSchema>;

export const CatalogEntityJsonReadInputSchema = z.strictObject({
  kind: z.enum(["person", "organization"]),
  ids: z.array(z.string().uuid()),
});
export type CatalogEntityJsonReadInput = z.infer<typeof CatalogEntityJsonReadInputSchema>;

export const CatalogEntityJsonReadCallSchema = z.strictObject({
  operation: z.enum(["entityJsonRead"]),
  data: CatalogEntityJsonReadInputSchema,
});
export type CatalogEntityJsonReadCall = z.infer<typeof CatalogEntityJsonReadCallSchema>;

export const CatalogEntityJsonReviewInputSchema = z.strictObject({
  json: z.string().max(4000000),
  originals: z.array(
    z.strictObject({
      id: z.string().uuid(),
      revision: z.string().min(64).max(64),
    }),
  ),
});
export type CatalogEntityJsonReviewInput = z.infer<typeof CatalogEntityJsonReviewInputSchema>;

export const CatalogEntityJsonReviewCallSchema = z.strictObject({
  operation: z.enum(["entityJsonReview"]),
  data: CatalogEntityJsonReviewInputSchema,
});
export type CatalogEntityJsonReviewCall = z.infer<typeof CatalogEntityJsonReviewCallSchema>;

export const CatalogEntityJsonSaveInputSchema = z.strictObject({
  ticket: z.string().max(8000000),
});
export type CatalogEntityJsonSaveInput = z.infer<typeof CatalogEntityJsonSaveInputSchema>;

export const CatalogEntityJsonSaveCallSchema = z.strictObject({
  operation: z.enum(["entityJsonSave"]),
  data: CatalogEntityJsonSaveInputSchema,
});
export type CatalogEntityJsonSaveCall = z.infer<typeof CatalogEntityJsonSaveCallSchema>;

export const CatalogEntitySelectionInputSchema = z.strictObject({
  kind: z.enum(["person", "organization"]),
  q: z.string().max(300).optional(),
  image: z.enum(["all", "with", "without"]).optional(),
  usage: z.enum(["all", "linked", "unlinked", "one"]).optional(),
  role: z.string().max(80).optional(),
  language: z.string().max(35).optional(),
});
export type CatalogEntitySelectionInput = z.infer<typeof CatalogEntitySelectionInputSchema>;

export const CatalogEntitySelectionCallSchema = z.strictObject({
  operation: z.enum(["entitySelection"]),
  data: CatalogEntitySelectionInputSchema,
});
export type CatalogEntitySelectionCall = z.infer<typeof CatalogEntitySelectionCallSchema>;

export const CatalogEntityListInputSchema = z.strictObject({
  kind: z.enum(["person", "organization"]),
  q: z.string().max(300).optional(),
  page: z.number().int().min(1).max(100000).optional(),
  image: z.enum(["all", "with", "without"]).optional(),
  usage: z.enum(["all", "linked", "unlinked", "one"]).optional(),
  role: z.string().max(80).optional(),
  language: z.string().max(35).optional(),
  sort: z.enum(["name", "works", "updated"]).optional(),
});
export type CatalogEntityListInput = z.infer<typeof CatalogEntityListInputSchema>;

export const CatalogEntityListCallSchema = z.strictObject({
  operation: z.enum(["entityList"]),
  data: CatalogEntityListInputSchema,
});
export type CatalogEntityListCall = z.infer<typeof CatalogEntityListCallSchema>;

export const CatalogEntityDetailInputSchema = z.strictObject({
  id: z.string().uuid(),
  kind: z.enum(["person", "organization"]),
});
export type CatalogEntityDetailInput = z.infer<typeof CatalogEntityDetailInputSchema>;

export const CatalogEntityDetailCallSchema = z.strictObject({
  operation: z.enum(["entityDetail"]),
  data: CatalogEntityDetailInputSchema,
});
export type CatalogEntityDetailCall = z.infer<typeof CatalogEntityDetailCallSchema>;

export const CatalogEntitySaveInputSchema = z.strictObject({
  id: z.union([z.string().uuid(), z.null()]),
  kind: z.enum(["person", "organization"]),
  revision: z.union([z.string().min(64).max(64), z.null()]),
  draft: z.strictObject({
    urls: z
      .array(
        z.strictObject({
          label: z.string().min(1).max(100),
          url: z.string().max(2000),
        }),
      )
      .optional(),
    relations: z
      .array(
        z.strictObject({
          id: z.union([z.string().uuid(), z.null()]),
          entityId: z.string().uuid(),
          entityName: z.string().min(1).max(300),
          direction: z.enum(["outgoing", "incoming"]),
          relationType: z.string().min(1).max(100),
          occurredOn: z.union([z.iso.date(), z.null()]),
          description: z.string().max(20000),
        }),
      )
      .optional(),
    name: z.string().min(1).max(300),
    sortName: z.string().min(1).max(300),
    description: z.string().max(20000),
    aliases: z.array(
      z.strictObject({
        id: z.union([z.string().uuid(), z.null()]),
        alias: z.string().min(1).max(300),
        language: z.union([z.string().max(30), z.null()]),
      }),
    ),
    profileAssetId: z.union([z.string().uuid(), z.null()]),
    credits: z.array(
      z.strictObject({
        workId: z.string().uuid(),
        workTitle: z.string(),
        roleId: z.string().uuid(),
        roleName: z.string(),
        roleLabel: z.string(),
        position: z.number().int().min(0).max(1000000),
        isPrimary: z.boolean(),
        languages: z.array(z.string()).optional(),
      }),
    ),
  }),
});
export type CatalogEntitySaveInput = z.infer<typeof CatalogEntitySaveInputSchema>;

export const CatalogEntitySaveCallSchema = z.strictObject({
  operation: z.enum(["entitySave"]),
  data: CatalogEntitySaveInputSchema,
});
export type CatalogEntitySaveCall = z.infer<typeof CatalogEntitySaveCallSchema>;

export const CatalogAssetRenamePreviewInputSchema = z.strictObject({
  ids: z.array(z.string().uuid()),
});
export type CatalogAssetRenamePreviewInput = z.infer<typeof CatalogAssetRenamePreviewInputSchema>;

export const CatalogAssetRenamePreviewCallSchema = z.strictObject({
  operation: z.enum(["assetRenamePreview"]),
  data: CatalogAssetRenamePreviewInputSchema,
});
export type CatalogAssetRenamePreviewCall = z.infer<typeof CatalogAssetRenamePreviewCallSchema>;

export const CatalogAssetRenameInputSchema = z.strictObject({
  items: z.array(
    z.strictObject({
      id: z.string().uuid(),
      oldPath: z.string().max(2000),
      newFileName: z.string().max(250),
      sha256: z.string().min(64).max(64),
    }),
  ),
});
export type CatalogAssetRenameInput = z.infer<typeof CatalogAssetRenameInputSchema>;

export const CatalogAssetRenameCallSchema = z.strictObject({
  operation: z.enum(["assetRename"]),
  data: CatalogAssetRenameInputSchema,
});
export type CatalogAssetRenameCall = z.infer<typeof CatalogAssetRenameCallSchema>;

export const CatalogAssetsInputSchema = z.strictObject({
  q: z.string().max(300).optional(),
  page: z.number().int().min(1).max(100000).optional(),
  pageSize: z.number().int().min(1).max(48).optional(),
  usage: z.enum(["all", "assigned", "unassigned"]).optional(),
  health: z.enum(["all", "problems", "missing", "healthy"]).optional(),
  role: z.enum(["all", "poster", "banner", "logo", "profile", "still"]).optional(),
  sort: z.enum(["newest", "oldest", "name", "size"]).optional(),
});
export type CatalogAssetsInput = z.infer<typeof CatalogAssetsInputSchema>;

export const CatalogAssetsCallSchema = z.strictObject({
  operation: z.enum(["assets"]),
  data: CatalogAssetsInputSchema,
});
export type CatalogAssetsCall = z.infer<typeof CatalogAssetsCallSchema>;

export const CatalogAssetDeleteInputSchema = z.strictObject({
  id: z.string().uuid(),
  expectedSha256: z.string().min(64).max(64),
});
export type CatalogAssetDeleteInput = z.infer<typeof CatalogAssetDeleteInputSchema>;

export const CatalogAssetDeleteCallSchema = z.strictObject({
  operation: z.enum(["assetDelete"]),
  data: CatalogAssetDeleteInputSchema,
});
export type CatalogAssetDeleteCall = z.infer<typeof CatalogAssetDeleteCallSchema>;

export const CatalogAssetDetailInputSchema = z.strictObject({
  id: z.string().uuid(),
});
export type CatalogAssetDetailInput = z.infer<typeof CatalogAssetDetailInputSchema>;

export const CatalogAssetDetailCallSchema = z.strictObject({
  operation: z.enum(["assetDetail"]),
  data: CatalogAssetDetailInputSchema,
});
export type CatalogAssetDetailCall = z.infer<typeof CatalogAssetDetailCallSchema>;

export const CatalogAssetOwnersInputSchema = z.strictObject({
  kind: z.enum(["title", "installment", "episode", "entity"]),
  role: z.enum(["poster", "banner", "logo", "profile", "still"]),
  q: z.string().max(300),
});
export type CatalogAssetOwnersInput = z.infer<typeof CatalogAssetOwnersInputSchema>;

export const CatalogAssetOwnersCallSchema = z.strictObject({
  operation: z.enum(["assetOwners"]),
  data: CatalogAssetOwnersInputSchema,
});
export type CatalogAssetOwnersCall = z.infer<typeof CatalogAssetOwnersCallSchema>;

export const CatalogAssetAssignInputSchema = z.strictObject({
  assetId: z.string().uuid(),
  ownerKind: z.enum(["title", "installment", "episode", "entity"]),
  ownerId: z.string().uuid(),
  role: z.enum(["poster", "banner", "logo", "profile", "still"]),
  expectedPrimaryId: z.union([z.string().uuid(), z.null()]),
  expectedPrimaryAssetId: z.union([z.string().uuid(), z.null()]),
});
export type CatalogAssetAssignInput = z.infer<typeof CatalogAssetAssignInputSchema>;

export const CatalogAssetAssignCallSchema = z.strictObject({
  operation: z.enum(["assetAssign"]),
  data: CatalogAssetAssignInputSchema,
});
export type CatalogAssetAssignCall = z.infer<typeof CatalogAssetAssignCallSchema>;

export const CatalogAssetUnlinkInputSchema = z.strictObject({
  assetId: z.string().uuid(),
  assignmentId: z.string().uuid(),
  expectedPrimary: z.boolean(),
});
export type CatalogAssetUnlinkInput = z.infer<typeof CatalogAssetUnlinkInputSchema>;

export const CatalogAssetUnlinkCallSchema = z.strictObject({
  operation: z.enum(["assetUnlink"]),
  data: CatalogAssetUnlinkInputSchema,
});
export type CatalogAssetUnlinkCall = z.infer<typeof CatalogAssetUnlinkCallSchema>;

export const CatalogEpisodeImagesInputSchema = z.strictObject({
  tmdbId: z.number().int().max(9007199254740991),
  season: z.number().int().min(0).max(9007199254740991),
  episode: z.number().int().max(9007199254740991),
});
export type CatalogEpisodeImagesInput = z.infer<typeof CatalogEpisodeImagesInputSchema>;

export const CatalogEpisodeImagesCallSchema = z.strictObject({
  operation: z.enum(["episodeImages"]),
  data: CatalogEpisodeImagesInputSchema,
});
export type CatalogEpisodeImagesCall = z.infer<typeof CatalogEpisodeImagesCallSchema>;

export const CatalogEditorCallSchema = z.union([
  CatalogContextEntityDetailCallSchema,
  CatalogContextEntitySaveCallSchema,
  CatalogContextEntityOptionsCallSchema,
  CatalogContextImagesCallSchema,
  CatalogContextPlanetDetailCallSchema,
  CatalogContextPlanetSaveCallSchema,
  CatalogContextPlanetWorksCallSchema,
  CatalogAwardListCallSchema,
  CatalogAwardDetailCallSchema,
  CatalogAwardSaveCallSchema,
  CatalogAwardDeleteCallSchema,
  CatalogPlanetDetailCallSchema,
  CatalogPlanetSaveCallSchema,
  CatalogPlanetDeleteCallSchema,
  CatalogPlanetOptionsCallSchema,
  CatalogPlanetWorksCallSchema,
  CatalogPlanetMoveCallSchema,
  CatalogEntityOptionsCallSchema,
  CatalogEntityRoleCreateCallSchema,
  CatalogEntityDeletePreviewCallSchema,
  CatalogEntityBulkDeleteCallSchema,
  CatalogEntityJsonReadCallSchema,
  CatalogEntityJsonReviewCallSchema,
  CatalogEntityJsonSaveCallSchema,
  CatalogEntitySelectionCallSchema,
  CatalogEntityListCallSchema,
  CatalogEntityDetailCallSchema,
  CatalogEntitySaveCallSchema,
  CatalogAssetRenamePreviewCallSchema,
  CatalogAssetRenameCallSchema,
  CatalogAssetsCallSchema,
  CatalogAssetDeleteCallSchema,
  CatalogAssetDetailCallSchema,
  CatalogAssetOwnersCallSchema,
  CatalogAssetAssignCallSchema,
  CatalogAssetUnlinkCallSchema,
  CatalogReadCallSchema,
  CatalogReviewCallSchema,
  CatalogSaveCallSchema,
  CatalogCreateCallSchema,
  CatalogParseCallSchema,
  CatalogLinksCallSchema,
  CatalogRefsCallSchema,
  CatalogSchemaCallSchema,
  CatalogVocabularyCallSchema,
  CatalogMediaCallSchema,
  CatalogSearchCallSchema,
  CatalogSeasonCallSchema,
  CatalogEpisodeImagesCallSchema,
  CatalogIngestCallSchema,
  CatalogUploadCallSchema,
  CatalogPreviewCallSchema,
]);
export type CatalogEditorCall = z.infer<typeof CatalogEditorCallSchema>;

export const CatalogEditorReplySchema = z.strictObject({
  result: z.json(),
});
export type CatalogEditorReply = z.infer<typeof CatalogEditorReplySchema>;

export const CatalogAssetsResultSchema = z.strictObject({
  items: z.array(
    z.strictObject({
      id: z.string().uuid(),
      path: z.string(),
      fileName: z.string(),
      mimeType: z.string(),
      byteSize: z.number(),
      width: z.number(),
      height: z.number(),
      sha256: z.string(),
      createdAt: z.string(),
      health: z.enum(["healthy", "missing", "unreadable", "size-mismatch", "deletion-error"]),
      assignmentCount: z.number(),
      roles: z.array(z.enum(["poster", "banner", "logo", "profile", "still"])),
    }),
  ),
  total: z.number(),
  page: z.number(),
  pageSize: z.number(),
});
export type CatalogAssetsResult = z.infer<typeof CatalogAssetsResultSchema>;

export const CatalogAssetDetailResultSchema = z.strictObject({
  asset: z.strictObject({
    id: z.string().uuid(),
    path: z.string(),
    fileName: z.string(),
    mimeType: z.string(),
    byteSize: z.number(),
    width: z.number(),
    height: z.number(),
    sha256: z.string(),
    createdAt: z.string(),
    health: z.enum(["healthy", "missing", "unreadable", "size-mismatch", "deletion-error"]),
    assignmentCount: z.number(),
    roles: z.array(z.enum(["poster", "banner", "logo", "profile", "still"])),
  }),
  assignments: z.array(
    z.strictObject({
      id: z.string().uuid(),
      ownerId: z.string().uuid(),
      ownerKind: z.enum(["title", "installment", "episode", "entity"]),
      ownerLabel: z.string(),
      ownerContext: z.string(),
      workId: z.union([z.string().uuid(), z.null()]),
      entityKind: z.union([z.enum(["person", "organization"]), z.null()]),
      role: z.enum(["poster", "banner", "logo", "profile", "still"]),
      isPrimary: z.boolean(),
    }),
  ),
  deleteBlockedReason: z.union([z.string(), z.null()]),
});
export type CatalogAssetDetailResult = z.infer<typeof CatalogAssetDetailResultSchema>;

export const CatalogAssetOwnersResultSchema = z.array(
  z.strictObject({
    id: z.string().uuid(),
    label: z.string(),
    context: z.string(),
    primaryAssetId: z.union([z.string().uuid(), z.null()]),
    primaryAssignmentId: z.union([z.string().uuid(), z.null()]),
  }),
);
export type CatalogAssetOwnersResult = z.infer<typeof CatalogAssetOwnersResultSchema>;

export const CatalogAssetAssignResultSchema = z.strictObject({
  assignmentId: z.string().uuid(),
});
export type CatalogAssetAssignResult = z.infer<typeof CatalogAssetAssignResultSchema>;

export const CatalogAssetUnlinkResultSchema = z.strictObject({
  removed: z.boolean(),
});
export type CatalogAssetUnlinkResult = z.infer<typeof CatalogAssetUnlinkResultSchema>;

export const CatalogAssetDeleteResultSchema = z.strictObject({
  removed: z.boolean(),
  fileRetained: z.boolean(),
});
export type CatalogAssetDeleteResult = z.infer<typeof CatalogAssetDeleteResultSchema>;

export const CatalogAssetRenamePreviewResultSchema = z.array(
  z.strictObject({
    id: z.string().uuid(),
    oldPath: z.string().max(2000),
    newFileName: z.string().max(250),
    sha256: z.string().min(64).max(64),
    oldFileName: z.string(),
    reason: z.union([z.string(), z.null()]),
  }),
);
export type CatalogAssetRenamePreviewResult = z.infer<typeof CatalogAssetRenamePreviewResultSchema>;

export const CatalogAssetRenameResultSchema = z.strictObject({
  renamed: z.number(),
  compatibilityLinksRetained: z.boolean(),
});
export type CatalogAssetRenameResult = z.infer<typeof CatalogAssetRenameResultSchema>;

export const CatalogEntityListResultSchema = z.strictObject({
  items: z.array(
    z.strictObject({
      id: z.string().uuid(),
      kind: z.enum(["person", "organization"]),
      name: z.string(),
      sortName: z.string(),
      description: z.string(),
      artworkId: z.union([z.string().uuid(), z.null()]),
      workCount: z.number(),
      roles: z.array(z.string()),
      updatedAt: z.string(),
    }),
  ),
  total: z.number(),
});
export type CatalogEntityListResult = z.infer<typeof CatalogEntityListResultSchema>;

export const CatalogEntityDetailResultSchema = z.strictObject({
  entity: z.strictObject({
    id: z.string().uuid(),
    kind: z.enum(["person", "organization"]),
    name: z.string(),
    sortName: z.string(),
    description: z.string(),
    artworkId: z.union([z.string().uuid(), z.null()]),
    workCount: z.number(),
    roles: z.array(z.string()),
    updatedAt: z.string(),
  }),
  draft: z.strictObject({
    urls: z
      .array(
        z.strictObject({
          label: z.string().min(1).max(100),
          url: z.string().max(2000),
        }),
      )
      .optional(),
    relations: z
      .array(
        z.strictObject({
          id: z.union([z.string().uuid(), z.null()]),
          entityId: z.string().uuid(),
          entityName: z.string().min(1).max(300),
          direction: z.enum(["outgoing", "incoming"]),
          relationType: z.string().min(1).max(100),
          occurredOn: z.union([z.iso.date(), z.null()]),
          description: z.string().max(20000),
        }),
      )
      .optional(),
    name: z.string().min(1).max(300),
    sortName: z.string().min(1).max(300),
    description: z.string().max(20000),
    aliases: z.array(
      z.strictObject({
        id: z.union([z.string().uuid(), z.null()]),
        alias: z.string().min(1).max(300),
        language: z.union([z.string().max(30), z.null()]),
      }),
    ),
    profileAssetId: z.union([z.string().uuid(), z.null()]),
    credits: z.array(
      z.strictObject({
        workId: z.string().uuid(),
        workTitle: z.string(),
        roleId: z.string().uuid(),
        roleName: z.string(),
        roleLabel: z.string(),
        position: z.number().int().min(0).max(1000000),
        isPrimary: z.boolean(),
        languages: z.array(z.string()).optional(),
      }),
    ),
  }),
  revision: z.string().min(64).max(64),
  links: z.array(
    z.strictObject({
      table: z.string(),
      count: z.number(),
    }),
  ),
  imageCount: z.number(),
});
export type CatalogEntityDetailResult = z.infer<typeof CatalogEntityDetailResultSchema>;

export const CatalogEntitySaveResultSchema = z.strictObject({
  id: z.string().uuid(),
  created: z.boolean(),
});
export type CatalogEntitySaveResult = z.infer<typeof CatalogEntitySaveResultSchema>;

export const CatalogEntityJsonReviewResultSchema = z.strictObject({
  ticket: z.string(),
  expiresAt: z.number(),
  records: z.array(
    z.strictObject({
      id: z.string(),
      name: z.string(),
      changes: z.array(
        z.strictObject({
          path: z.string(),
          before: z.union([z.json(), z.null()]),
          after: z.union([z.json(), z.null()]),
        }),
      ),
    }),
  ),
});
export type CatalogEntityJsonReviewResult = z.infer<typeof CatalogEntityJsonReviewResultSchema>;

export const CatalogEntityOptionsResultSchema = z.strictObject({
  works: z.array(
    z.strictObject({
      id: z.string().uuid(),
      title: z.string(),
      year: z.union([z.number(), z.null()]),
      titleAr: z.union([z.string(), z.null()]).optional(),
      posterId: z.union([z.string().uuid(), z.null()]).optional(),
      aliases: z.array(z.string()).optional(),
      score: z.union([z.number(), z.null()]).optional(),
    }),
  ),
  roles: z.array(
    z.strictObject({
      id: z.string().uuid(),
      name: z.string(),
      label: z.string(),
      slug: z.string(),
      active: z.boolean(),
    }),
  ),
});
export type CatalogEntityOptionsResult = z.infer<typeof CatalogEntityOptionsResultSchema>;

export const CatalogEntityRoleCreateResultSchema = z.strictObject({
  id: z.string().uuid(),
});
export type CatalogEntityRoleCreateResult = z.infer<typeof CatalogEntityRoleCreateResultSchema>;

export const CatalogEntityDeletePreviewResultSchema = z.array(
  z.strictObject({
    entity: z.strictObject({
      id: z.string().uuid(),
      kind: z.enum(["person", "organization"]),
      name: z.string(),
      sortName: z.string(),
      description: z.string(),
      artworkId: z.union([z.string().uuid(), z.null()]),
      workCount: z.number(),
      roles: z.array(z.string()),
      updatedAt: z.string(),
    }),
    draft: z.strictObject({
      urls: z
        .array(
          z.strictObject({
            label: z.string().min(1).max(100),
            url: z.string().max(2000),
          }),
        )
        .optional(),
      relations: z
        .array(
          z.strictObject({
            id: z.union([z.string().uuid(), z.null()]),
            entityId: z.string().uuid(),
            entityName: z.string().min(1).max(300),
            direction: z.enum(["outgoing", "incoming"]),
            relationType: z.string().min(1).max(100),
            occurredOn: z.union([z.iso.date(), z.null()]),
            description: z.string().max(20000),
          }),
        )
        .optional(),
      name: z.string().min(1).max(300),
      sortName: z.string().min(1).max(300),
      description: z.string().max(20000),
      aliases: z.array(
        z.strictObject({
          id: z.union([z.string().uuid(), z.null()]),
          alias: z.string().min(1).max(300),
          language: z.union([z.string().max(30), z.null()]),
        }),
      ),
      profileAssetId: z.union([z.string().uuid(), z.null()]),
      credits: z.array(
        z.strictObject({
          workId: z.string().uuid(),
          workTitle: z.string(),
          roleId: z.string().uuid(),
          roleName: z.string(),
          roleLabel: z.string(),
          position: z.number().int().min(0).max(1000000),
          isPrimary: z.boolean(),
          languages: z.array(z.string()).optional(),
        }),
      ),
    }),
    revision: z.string().min(64).max(64),
    links: z.array(
      z.strictObject({
        table: z.string(),
        count: z.number(),
      }),
    ),
    imageCount: z.number(),
  }),
);
export type CatalogEntityDeletePreviewResult = z.infer<
  typeof CatalogEntityDeletePreviewResultSchema
>;

export const CatalogEntityBulkDeleteResultSchema = z.strictObject({
  deleted: z.number(),
  removedCredits: z.number(),
});
export type CatalogEntityBulkDeleteResult = z.infer<typeof CatalogEntityBulkDeleteResultSchema>;

export const CatalogEntityJsonReadResultSchema = z.strictObject({
  document: z.strictObject({
    schemaVersion: z.number(),
    target: z.enum(["people", "studios"]),
    records: z.array(
      z.strictObject({
        urls: z
          .array(
            z.strictObject({
              label: z.string().min(1).max(100),
              url: z.string().max(2000),
            }),
          )
          .optional(),
        relations: z
          .array(
            z.strictObject({
              id: z.union([z.string().uuid(), z.null()]),
              entityId: z.string().uuid(),
              entityName: z.string().min(1).max(300),
              direction: z.enum(["outgoing", "incoming"]),
              relationType: z.string().min(1).max(100),
              occurredOn: z.union([z.iso.date(), z.null()]),
              description: z.string().max(20000),
            }),
          )
          .optional(),
        id: z.string().uuid(),
        name: z.string().min(1).max(300),
        sortName: z.string().min(1).max(300),
        description: z.string().max(20000),
        aliases: z.array(
          z.strictObject({
            id: z.union([z.string().uuid(), z.null()]),
            alias: z.string().min(1).max(300),
            language: z.union([z.string().max(30), z.null()]),
          }),
        ),
        profileImage: z.union([z.string().max(2000), z.null()]),
        credits: z.array(
          z.strictObject({
            work: z.string().min(1).max(300),
            role: z.string().min(1).max(300),
            position: z.number().int().min(0).max(1000000),
            isPrimary: z.boolean(),
            languages: z.array(z.string()).optional(),
          }),
        ),
      }),
    ),
  }),
  originals: z.array(
    z.strictObject({
      id: z.string().uuid(),
      revision: z.string().min(64).max(64),
    }),
  ),
  previews: z.array(
    z.strictObject({
      id: z.string().uuid(),
      kind: z.enum(["person", "organization"]),
      name: z.string(),
      sortName: z.string(),
      description: z.string(),
      artworkId: z.union([z.string().uuid(), z.null()]),
      workCount: z.number(),
      roles: z.array(z.string()),
      updatedAt: z.string(),
    }),
  ),
});
export type CatalogEntityJsonReadResult = z.infer<typeof CatalogEntityJsonReadResultSchema>;

export const CatalogEntityJsonSaveResultSchema = z.strictObject({
  saved: z.number(),
});
export type CatalogEntityJsonSaveResult = z.infer<typeof CatalogEntityJsonSaveResultSchema>;

export const CatalogPlanetOptionsResultSchema = z.strictObject({
  planets: z.array(
    z.strictObject({
      id: z.string().uuid(),
      name: z.string(),
      englishName: z.union([z.string(), z.null()]),
      icon: z.string(),
      description: z.string(),
      active: z.boolean(),
      count: z.number(),
      displayOrder: z.number().int().min(-9007199254740991).max(9007199254740991),
    }),
  ),
  unassigned: z.number(),
});
export type CatalogPlanetOptionsResult = z.infer<typeof CatalogPlanetOptionsResultSchema>;

export const CatalogPlanetWorksResultSchema = z.strictObject({
  items: z.array(
    z.strictObject({
      id: z.string().uuid(),
      title: z.string(),
      englishTitle: z.string(),
      year: z.union([z.number(), z.null()]),
      posterId: z.union([z.string().uuid(), z.null()]),
      memberships: z.array(
        z.strictObject({
          id: z.string().uuid(),
          name: z.string(),
          icon: z.string(),
          rank: z.union([z.number().int().min(-9007199254740991).max(9007199254740991), z.null()]),
        }),
      ),
      revision: z.string().min(64).max(64),
    }),
  ),
  total: z.number(),
});
export type CatalogPlanetWorksResult = z.infer<typeof CatalogPlanetWorksResultSchema>;

export const CatalogPlanetMoveResultSchema = z.strictObject({
  moved: z.number(),
});
export type CatalogPlanetMoveResult = z.infer<typeof CatalogPlanetMoveResultSchema>;

export const CatalogPlanetDetailResultSchema = z.strictObject({
  id: z.string().uuid(),
  draft: z.strictObject({
    slug: z.string(),
    name: z.string().min(1).max(300),
    englishName: z.union([z.string().max(300), z.null()]),
    icon: z.string().min(1).max(64),
    description: z.string().max(20000),
    primaryColor: z.string(),
    secondaryColor: z.string(),
    displayOrder: z.number().int().min(0).max(1000000),
    active: z.boolean(),
  }),
  revision: z.string().min(64).max(64),
  links: z.array(
    z.strictObject({
      table: z.string(),
      count: z.number().int().min(0).max(9007199254740991),
    }),
  ),
});
export type CatalogPlanetDetailResult = z.infer<typeof CatalogPlanetDetailResultSchema>;

export const CatalogPlanetSaveResultSchema = z.strictObject({
  id: z.string().uuid(),
  created: z.boolean(),
});
export type CatalogPlanetSaveResult = z.infer<typeof CatalogPlanetSaveResultSchema>;

export const CatalogPlanetDeleteResultSchema = z.strictObject({
  removed: z.boolean(),
});
export type CatalogPlanetDeleteResult = z.infer<typeof CatalogPlanetDeleteResultSchema>;

export const ServerInfoSchema = z.strictObject({
  product: z.enum(["nahhasio"]),
  name: z.string().min(1).max(100),
  version: z.string().max(64),
  apiVersion: z.number().int().min(1),
  serverId: z.string().uuid().optional(),
  capabilities: z
    .strictObject({
      artworkVariants: z.boolean().optional(),
      rememberedAccounts: z.boolean().optional(),
      storedMedia: z.boolean().optional(),
      torrentPlayback: z.boolean().optional(),
    })
    .optional(),
});
export type ServerInfo = z.infer<typeof ServerInfoSchema>;

export const TrackingChangeSchema = z.strictObject({
  installmentId: z.string().uuid(),
  episodeId: z.string().uuid().nullable(),
  expectedUpdatedAt: z.string().max(64).nullable(),
  isPlayed: z.boolean().nullable(),
  positionSeconds: z.number().int().min(0).max(31536000).nullable(),
  durationSeconds: z.number().int().min(0).max(31536000).nullable(),
  expectedRevision: z.number().int().min(0).nullable().optional(),
});
export type TrackingChange = z.infer<typeof TrackingChangeSchema>;

export const AdminWorkSelectionSchema = z.array(
  z.strictObject({
    id: z.string().uuid(),
    name: z.string(),
  }),
);
export type AdminWorkSelection = z.infer<typeof AdminWorkSelectionSchema>;

export const CatalogEntitySelectionResultSchema = z.array(
  z.strictObject({
    id: z.string().uuid(),
    name: z.string(),
  }),
);
export type CatalogEntitySelectionResult = z.infer<typeof CatalogEntitySelectionResultSchema>;

export const DatabaseColumnSchema = z.strictObject({
  name: z.string(),
  dataType: z.string(),
  nullable: z.boolean(),
  primary: z.boolean(),
  generated: z.boolean(),
  defaultValue: z.string().nullable(),
  enumValues: z.array(z.string()),
  protected: z.boolean(),
});
export type DatabaseColumn = z.infer<typeof DatabaseColumnSchema>;

export const DatabaseTableSchema = z.strictObject({
  name: z.string(),
  columns: z.array(DatabaseColumnSchema),
});
export type DatabaseTable = z.infer<typeof DatabaseTableSchema>;

export const DatabaseSchemaSchema = z.strictObject({
  tables: z.array(DatabaseTableSchema),
});
export type DatabaseSchema = z.infer<typeof DatabaseSchemaSchema>;

export const DatabasePageSchema = z.strictObject({
  table: z.string(),
  page: z.number().int(),
  pageSize: z.number().int(),
  total: z.number().int(),
  rows: z.array(z.record(z.string(), z.json())),
});
export type DatabasePage = z.infer<typeof DatabasePageSchema>;

export const DeviceRegistrationSchema = z.strictObject({
  installationId: z.string().uuid(),
  name: z.string().min(1).max(80),
  platform: z.enum(["linux", "windows", "macos", "android"]),
});
export type DeviceRegistration = z.infer<typeof DeviceRegistrationSchema>;

export const DeviceRegisteredSchema = z.strictObject({
  deviceId: z.string().uuid(),
});
export type DeviceRegistered = z.infer<typeof DeviceRegisteredSchema>;

export const CatalogEpisodeImagesResultSchema = z.array(
  z.strictObject({
    url: z.string(),
    previewUrl: z.string(),
    width: z.number().int().max(9007199254740991),
    height: z.number().int().max(9007199254740991),
  }),
);
export type CatalogEpisodeImagesResult = z.infer<typeof CatalogEpisodeImagesResultSchema>;

export const CommentMutationSchema = z.strictObject({
  action: z.enum(["create", "update", "delete"]),
  kind: z.enum(["comment", "review"]).optional(),
  rating: z.number().int().min(1).max(5).optional(),
  commentId: z.string().uuid().nullable().optional(),
  parentId: z.string().uuid().nullable().optional(),
  body: z.string().max(1200).optional(),
  containsSpoilers: z.boolean().optional(),
});
export type CommentMutation = z.infer<typeof CommentMutationSchema>;

export const CommentChangedSchema = z.strictObject({
  id: z.string().uuid(),
  deleted: z.boolean(),
});
export type CommentChanged = z.infer<typeof CommentChangedSchema>;

export const PublicProfileSchema = z.strictObject({
  id: z.string().uuid(),
  name: z.string(),
  bio: z.string(),
  avatarKey: z.string(),
  joinedAt: z.string(),
});
export type PublicProfile = z.infer<typeof PublicProfileSchema>;

export const ProfileSectionSchema = z.enum([
  "watched",
  "watching",
  "favorites",
  "ratings",
  "follows",
  "saved",
  "comments",
  "reviews",
  "collections",
  "notes",
  "history",
  "saved-views",
  "downloads",
  "recommendations",
  "events",
  "reactions",
  "notifications",
  "preferences",
  "devices",
  "policies",
]);
export type ProfileSection = z.infer<typeof ProfileSectionSchema>;

export const ProfileOverviewSchema = z.strictObject({
  owner: z.boolean(),
  stats: z.array(
    z.strictObject({
      key: ProfileSectionSchema,
      label: z.string(),
      value: z.number().int(),
    }),
  ),
  viewing: z
    .strictObject({
      works: z.number().int(),
      episodes: z.number().int(),
      movies: z.number().int(),
      recordedSeconds: z.number().int(),
    })
    .nullable(),
});
export type ProfileOverview = z.infer<typeof ProfileOverviewSchema>;

export const ProfileEntrySchema = z.strictObject({
  id: z.string(),
  name: z.string(),
  body: z.string().nullable(),
  workId: z.string().nullable(),
  artworkId: z.string().nullable(),
  createdAt: z.string().nullable(),
  detail: z.string().nullable(),
  value: z.number().int().nullable(),
  spoiler: z.boolean(),
  status: z.string().nullable(),
});
export type ProfileEntry = z.infer<typeof ProfileEntrySchema>;

export const ProfileEntriesSchema = z.strictObject({
  items: z.array(ProfileEntrySchema),
  total: z.number().int(),
  page: z.number().int(),
  pageSize: z.number().int(),
});
export type ProfileEntries = z.infer<typeof ProfileEntriesSchema>;

export const ServerIdentitySchema = z.strictObject({
  id: z.string(),
  name: z.string(),
  revision: z.string(),
});
export type ServerIdentity = z.infer<typeof ServerIdentitySchema>;

export const SubtitleProviderStatusSchema = z.strictObject({
  configured: z.boolean(),
  downloads: z.boolean(),
  source: z.enum(["server", "none"]),
});
export type SubtitleProviderStatus = z.infer<typeof SubtitleProviderStatusSchema>;

export const SubtitleSearchSchema = z.strictObject({
  query: z.string().min(1).max(200),
  language: z.enum(["ar", "en", "fr", "es"]),
  year: z.number().int().min(1880).max(2200).nullable().optional(),
  season: z.number().int().min(0).max(1000).nullable().optional(),
  episode: z.number().int().min(0).max(10000).nullable().optional(),
  page: z.number().int().min(1).max(100),
  imdbId: z.string().nullable().optional(),
  tmdbId: z.number().int().min(1).max(2147483647).nullable().optional(),
});
export type SubtitleSearch = z.infer<typeof SubtitleSearchSchema>;

export const SubtitleSearchResultSchema = z.strictObject({
  fileId: z.number().int().min(1).max(9007199254740991),
  release: z.string(),
  fileName: z.string(),
  language: z.string(),
  downloads: z.number().int().min(0),
  hearingImpaired: z.boolean(),
  machineTranslated: z.boolean(),
  aiTranslated: z.boolean(),
});
export type SubtitleSearchResult = z.infer<typeof SubtitleSearchResultSchema>;

export const SubdlResultsSchema = z.strictObject({
  items: z.array(
    z.strictObject({
      releaseId: z.string(),
      fileId: z.string(),
      release: z.string(),
      fileName: z.string(),
      language: z.string(),
    }),
  ),
  page: z.number().int().min(1).max(100),
  totalPages: z.number().int().min(1).max(100),
});
export type SubdlResults = z.infer<typeof SubdlResultsSchema>;

export const SubtitleSearchResultsSchema = z.strictObject({
  items: z.array(SubtitleSearchResultSchema),
  page: z.number().int().min(0),
  totalPages: z.number().int().min(0),
});
export type SubtitleSearchResults = z.infer<typeof SubtitleSearchResultsSchema>;

export const SettingsPolicySummarySchema = z.strictObject({
  audience: z.string(),
  age: z.string(),
  sexualityRisk: z.string(),
  behavioralRisk: z.string(),
  theologyRisk: z.string(),
  hasInclusionFilter: z.boolean(),
});
export type SettingsPolicySummary = z.infer<typeof SettingsPolicySummarySchema>;

export const SettingsAccountSchema = z.strictObject({
  id: z.string().uuid(),
  name: z.string(),
  avatarKey: z.string(),
  kind: z.string(),
  status: z.string(),
  lastSeenAt: z.string().nullable(),
  discoverable: z.boolean(),
  access: z.enum(["allowed", "blocked", "custom"]),
  policy: SettingsPolicySummarySchema.nullable(),
  revision: z.string(),
  editable: z.boolean(),
});
export type SettingsAccount = z.infer<typeof SettingsAccountSchema>;

export const SettingsDeviceSchema = z.strictObject({
  id: z.string().uuid(),
  name: z.string(),
  platform: z.string(),
  lastSeenAt: z.string().nullable(),
  revoked: z.boolean(),
  current: z.boolean().nullable(),
  revision: z.string(),
});
export type SettingsDevice = z.infer<typeof SettingsDeviceSchema>;

export const SettingsAccountsSchema = z.strictObject({
  rows: z.array(SettingsAccountSchema),
  total: z.number().int().min(0),
});
export type SettingsAccounts = z.infer<typeof SettingsAccountsSchema>;

export const SettingsDevicesSchema = z.strictObject({
  rows: z.array(SettingsDeviceSchema),
  total: z.number().int().min(0),
});
export type SettingsDevices = z.infer<typeof SettingsDevicesSchema>;

export const SettingsAccountChangeSchema = z.strictObject({
  expectedRevision: z.string(),
  name: z.string().min(1).max(80),
  discoverable: z.boolean(),
  access: z.boolean().optional(),
  suspended: z.boolean().optional(),
  signOut: z.boolean().optional(),
});
export type SettingsAccountChange = z.infer<typeof SettingsAccountChangeSchema>;

export const SettingsDeviceRevocationSchema = z.strictObject({
  expectedRevision: z.string(),
  revoke: z.boolean(),
});
export type SettingsDeviceRevocation = z.infer<typeof SettingsDeviceRevocationSchema>;

export const SettingsAccessChangedSchema = z.strictObject({
  ok: z.boolean(),
});
export type SettingsAccessChanged = z.infer<typeof SettingsAccessChangedSchema>;

export const ProviderKeyUpdateSchema = z.strictObject({
  expectedRevision: z.number().int().min(0),
  provider: z.enum(["tmdb", "fanart"]),
  action: z.enum(["set", "disable", "environment"]),
  key: z.string().min(8).max(4096).optional(),
});
export type ProviderKeyUpdate = z.infer<typeof ProviderKeyUpdateSchema>;

export const ProviderKeyTestSchema = z.strictObject({
  provider: z.enum(["tmdb", "fanart"]),
});
export type ProviderKeyTest = z.infer<typeof ProviderKeyTestSchema>;

export const ProviderKeyTestResultSchema = z.strictObject({
  status: z.enum(["ok", "rejected", "unconfigured", "rate-limited", "unavailable"]),
});
export type ProviderKeyTestResult = z.infer<typeof ProviderKeyTestResultSchema>;

export const TorrentAddonDraftSchema = z.strictObject({
  name: z.string(),
  url: z.string().nullable().optional(),
  config: z.string().nullable().optional(),
  keep: z.number().int().min(0).nullable().optional(),
});
export type TorrentAddonDraft = z.infer<typeof TorrentAddonDraftSchema>;

export const TorrentAddonUpdateSchema = z.strictObject({
  expectedRevision: z.number().int().min(0),
  addons: z.array(TorrentAddonDraftSchema),
});
export type TorrentAddonUpdate = z.infer<typeof TorrentAddonUpdateSchema>;

export const TorrentAddonSummarySchema = z.strictObject({
  name: z.string(),
  hasConfig: z.boolean(),
});
export type TorrentAddonSummary = z.infer<typeof TorrentAddonSummarySchema>;

export const TorrentAddonSettingsSchema = z.strictObject({
  revision: z.number().int().min(0),
  editable: z.boolean(),
  invalid: z.boolean(),
  source: z.enum(["server", "environment", "unconfigured"]),
  approvedHosts: z.array(z.string()),
  addons: z.array(TorrentAddonSummarySchema),
});
export type TorrentAddonSettings = z.infer<typeof TorrentAddonSettingsSchema>;

export const TorrentAddonErrorsSchema = z.strictObject({
  errors: z.record(z.string(), z.string()),
});
export type TorrentAddonErrors = z.infer<typeof TorrentAddonErrorsSchema>;

export const TorrentAddonSaveResultSchema = z.union([
  TorrentAddonSettingsSchema,
  TorrentAddonErrorsSchema,
]);
export type TorrentAddonSaveResult = z.infer<typeof TorrentAddonSaveResultSchema>;

export const TorrentAddonPreviewSchema = z.strictObject({
  addons: z.union([z.array(TorrentAddonSummarySchema), z.null()]),
  errors: z.record(z.string(), z.string()),
});
export type TorrentAddonPreview = z.infer<typeof TorrentAddonPreviewSchema>;

export const ProviderKeyStatusSchema = z.strictObject({
  configured: z.boolean(),
  source: z.enum(["server", "environment", "disabled", "unconfigured"]),
});
export type ProviderKeyStatus = z.infer<typeof ProviderKeyStatusSchema>;

export const ProviderSettingsSchema = z.strictObject({
  revision: z.number().int().min(0),
  editable: z.boolean(),
  tmdb: ProviderKeyStatusSchema,
  fanart: ProviderKeyStatusSchema,
});
export type ProviderSettings = z.infer<typeof ProviderSettingsSchema>;

export const ServerSettingsSchema = z.strictObject({
  server: ServerIdentitySchema,
  providers: ProviderSettingsSchema,
});
export type ServerSettings = z.infer<typeof ServerSettingsSchema>;

export const ServerRenameSchema = z.strictObject({
  name: z.string().min(1).max(100),
  expectedRevision: z.string(),
});
export type ServerRename = z.infer<typeof ServerRenameSchema>;

export const ServerOverviewSchema = z.strictObject({
  server: ServerIdentitySchema,
  version: z.string(),
  apiVersion: z.number().int().min(0),
  uptimeSeconds: z.number().int().min(0),
  database: z.enum(["connected"]),
  schema: z.strictObject({
    compatible: z.boolean(),
    applied: z.number().int().min(0).nullable(),
    pending: z.number().int().min(0).nullable(),
  }),
  counts: z.strictObject({
    works: z.number().int().min(0),
    installments: z.number().int().min(0),
    episodes: z.number().int().min(0),
    artwork: z.number().int().min(0),
    artworkBytes: z.number().int().min(0),
    accounts: z.number().int().min(0),
    sessions: z.number().int().min(0),
    databaseBytes: z.number().int().min(0),
  }),
  insights: z.strictObject({
    formats: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    workflow: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    statuses: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    languages: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    additions: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    artworkRoles: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    genres: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    missing: z.array(
      z.strictObject({
        key: z.string(),
        value: z.number().int().min(0),
      }),
    ),
    unattachedImages: z.number().int().min(0),
    episodesMissing: z.number().int().min(0),
    episodesEligible: z.number().int().min(0),
    people: z.number().int().min(0),
    studios: z.number().int().min(0),
    episodeTargets: z.array(
      z.strictObject({
        id: z.string().uuid(),
        number: z.number(),
        workId: z.string().uuid(),
        workName: z.string(),
        tmdbId: z.number().int(),
        season: z.number().int(),
      }),
    ),
    recentActivity: z.array(
      z.strictObject({
        key: z.string(),
        action: z.string(),
        summary: z.string(),
        createdAt: z.string(),
      }),
    ),
    kinds: z
      .array(
        z.strictObject({
          key: z.string(),
          value: z.number().int().min(0),
        }),
      )
      .optional(),
  }),
  checks: z.array(
    z.strictObject({
      key: z.string(),
      label: z.string(),
      ok: z.boolean(),
      detail: z.string(),
    }),
  ),
});
export type ServerOverview = z.infer<typeof ServerOverviewSchema>;

export const CatalogAwardListResultSchema = z.strictObject({
  rows: z.array(z.record(z.string(), z.json())),
  total: z.number(),
  counts: z.record(z.string(), z.number()),
});
export type CatalogAwardListResult = z.infer<typeof CatalogAwardListResultSchema>;

export const CatalogAwardDetailResultSchema = z.strictObject({
  row: z.record(z.string(), z.json()),
  revision: z.string().min(64).max(64),
  links: z.array(
    z.strictObject({
      table: z.string(),
      count: z.number(),
    }),
  ),
});
export type CatalogAwardDetailResult = z.infer<typeof CatalogAwardDetailResultSchema>;

export const CatalogAwardSaveResultSchema = z.strictObject({
  id: z.string().uuid(),
  created: z.boolean(),
});
export type CatalogAwardSaveResult = z.infer<typeof CatalogAwardSaveResultSchema>;

export const CatalogAwardDeleteResultSchema = z.strictObject({
  removed: z.boolean(),
});
export type CatalogAwardDeleteResult = z.infer<typeof CatalogAwardDeleteResultSchema>;

export const TrailerEntrySchema = z.strictObject({
  work: WorkSummarySchema,
  trailer: TrailerSchema,
});
export type TrailerEntry = z.infer<typeof TrailerEntrySchema>;

export const TrailersPageSchema = z.strictObject({
  items: z.array(TrailerEntrySchema),
  total: z.number().int().min(0),
  page: z.number().int().min(1),
  pageSize: z.number().int().min(1),
});
export type TrailersPage = z.infer<typeof TrailersPageSchema>;

export const MaintenanceJobSchema = z.strictObject({
  id: z.string(),
  operation: z.string(),
  state: z.string(),
  stage: z.string(),
  message: z.string(),
});
export type MaintenanceJob = z.infer<typeof MaintenanceJobSchema>;

export const ServerBackupSchema = z.strictObject({
  id: z.string(),
  createdAt: z.string(),
  reason: z.string(),
  byteSize: z.number().int().min(0),
  version: z.string(),
  schema: z.string(),
});
export type ServerBackup = z.infer<typeof ServerBackupSchema>;

export const InstalledUpdateSchema = z.strictObject({
  state: z.string(),
  currentVersion: z.string(),
  availableVersion: z.string().optional(),
  message: z.string().optional(),
});
export type InstalledUpdate = z.infer<typeof InstalledUpdateSchema>;

export const ServerBackupPolicyStatusSchema = z.strictObject({
  dailyEnabled: z.boolean(),
  retainDaily: z.number().int().min(1).max(30),
  timerActive: z.boolean(),
  schedule: z.string(),
  retainCheckpoints: z.number().int(),
});
export type ServerBackupPolicyStatus = z.infer<typeof ServerBackupPolicyStatusSchema>;

export const ServerOperationsSchema = z.strictObject({
  version: z.number().int(),
  available: z.boolean(),
  backups: z.array(ServerBackupSchema),
  update: InstalledUpdateSchema,
  activeJob: MaintenanceJobSchema.nullable(),
  lastJob: MaintenanceJobSchema.nullable(),
  supportedOperations: z.array(z.string()).optional(),
  backupPolicy: ServerBackupPolicyStatusSchema.optional(),
});
export type ServerOperations = z.infer<typeof ServerOperationsSchema>;

export const ServerBackupPolicySchema = z.strictObject({
  dailyEnabled: z.boolean(),
  retainDaily: z.number().int().min(1).max(30),
});
export type ServerBackupPolicy = z.infer<typeof ServerBackupPolicySchema>;

export const ServerOperationRequestSchema = z.strictObject({
  id: z.string().uuid(),
  operation: z.enum([
    "backup",
    "restore",
    "check-update",
    "update",
    "upgrade-schema",
    "configure-backups",
  ]),
  backupId: z.string().max(80).optional(),
  confirmation: z.string().max(80).optional(),
  backupPolicy: ServerBackupPolicySchema.optional(),
});
export type ServerOperationRequest = z.infer<typeof ServerOperationRequestSchema>;

export const ServerOperationQueuedSchema = z.strictObject({
  id: z.string(),
  state: z.enum(["queued"]),
});
export type ServerOperationQueued = z.infer<typeof ServerOperationQueuedSchema>;

export const ClientUpdateStatusSchema = z.strictObject({
  available: z.boolean(),
  state: z.string(),
  currentVersion: z.string(),
  availableVersion: z.string().nullable(),
  message: z.string(),
  pendingVersion: z.string().nullable(),
  automatic: z.boolean().nullable(),
  lastCheck: z.number().int().nullable(),
  manager: z.enum(["flatpak", "development", "external"]),
});
export type ClientUpdateStatus = z.infer<typeof ClientUpdateStatusSchema>;

export const LoginAccountSchema = z.strictObject({
  id: z.string().uuid(),
  name: z.string(),
  avatarKey: z.string(),
});
export type LoginAccount = z.infer<typeof LoginAccountSchema>;

export const LoginAccountsSchema = z.array(LoginAccountSchema);
export type LoginAccounts = z.infer<typeof LoginAccountsSchema>;

export const RenewalRequestSchema = z.strictObject({
  renewalToken: z.string().min(69).max(69),
  installationId: z.string().uuid(),
  accessToken: z.string().min(68).max(68),
});
export type RenewalRequest = z.infer<typeof RenewalRequestSchema>;

export const ServerMediaFileSchema = z.strictObject({
  id: z.string().uuid(),
  workId: z.string().uuid(),
  workTitle: z.string(),
  installmentId: z.string().uuid(),
  installmentTitle: z.string(),
  episodeId: z.string().uuid().nullable(),
  episodeTitle: z.string().nullable(),
  episodeNumber: z.string().nullable(),
  relativePath: z.string().nullable(),
  byteSize: z.number().int().min(0).nullable(),
  durationSeconds: z.number().int().min(0).nullable(),
  availability: z.enum(["unknown", "present", "missing", "unreadable"]),
  probeMetadata: z.json(),
  lastVerifiedAt: z.string().nullable(),
  sha256: z.string().nullable(),
  isTrashed: z.boolean(),
  trashExpiresAt: z.string().nullable(),
  revision: z.string().optional(),
});
export type ServerMediaFile = z.infer<typeof ServerMediaFileSchema>;

export const ServerMediaFilesSchema = z.array(ServerMediaFileSchema);
export type ServerMediaFiles = z.infer<typeof ServerMediaFilesSchema>;

export const ServerMediaPageSchema = z.strictObject({
  items: ServerMediaFilesSchema,
  total: z.number().int(),
  page: z.number().int(),
  pageSize: z.number().int(),
  trashBytes: z.number().int().min(0),
  trashFiles: z.number().int().min(0),
});
export type ServerMediaPage = z.infer<typeof ServerMediaPageSchema>;

export const MediaIncomingFileSchema = z.strictObject({
  relativePath: z.string(),
  byteSize: z.number().int(),
  modifiedSeconds: z.number().int(),
});
export type MediaIncomingFile = z.infer<typeof MediaIncomingFileSchema>;

export const MediaIncomingSchema = z.strictObject({
  files: z.array(MediaIncomingFileSchema),
  folders: z.array(z.string()),
  truncated: z.boolean(),
  total: z.number().int().min(0),
  page: z.number().int().min(1),
  pageSize: z.number().int().min(1),
});
export type MediaIncoming = z.infer<typeof MediaIncomingSchema>;

export const MediaImportItemSchema = z.strictObject({
  relativePath: z.string(),
  installmentId: z.string().uuid(),
  episodeId: z.string().uuid().nullable(),
  byteSize: z.number().int().min(0),
  modifiedSeconds: z.number().int(),
  copy: z.boolean(),
  youtubeId: z.string().nullable().optional(),
  quality: z.enum(["720", "1080", "best"]).nullable().optional(),
  sourceRoot: z.enum(["incoming", "library"]).optional(),
});
export type MediaImportItem = z.infer<typeof MediaImportItemSchema>;

export const MediaImportRequestSchema = z.strictObject({
  workId: z.string().uuid(),
  items: z.array(MediaImportItemSchema),
  idempotencyKey: z.string().min(1).max(100),
});
export type MediaImportRequest = z.infer<typeof MediaImportRequestSchema>;

export const MediaQueuedSchema = z.strictObject({
  id: z.string().uuid(),
});
export type MediaQueued = z.infer<typeof MediaQueuedSchema>;

export const MediaJobSchema = z.strictObject({
  id: z.string().uuid(),
  type: z.string(),
  status: z.enum(["queued", "running", "completed", "failed", "cancelled"]),
  progress: z.number().int().min(0).max(100),
  result: z.json(),
  error: z.string().nullable(),
  createdAt: z.string(),
  cancelRequested: z.boolean(),
  label: z.string().optional(),
});
export type MediaJob = z.infer<typeof MediaJobSchema>;

export const MediaJobsSchema = z.array(MediaJobSchema);
export type MediaJobs = z.infer<typeof MediaJobsSchema>;

export const MediaJobControlSchema = z.strictObject({
  action: z.enum(["cancel", "retry"]),
});
export type MediaJobControl = z.infer<typeof MediaJobControlSchema>;

export const MediaActionResultSchema = z.strictObject({
  ok: z.boolean(),
});
export type MediaActionResult = z.infer<typeof MediaActionResultSchema>;

export const YoutubePreviewRequestSchema = z.strictObject({
  url: z.string(),
});
export type YoutubePreviewRequest = z.infer<typeof YoutubePreviewRequestSchema>;

export const YoutubePreviewEntrySchema = z.strictObject({
  videoId: z.string().nullable(),
  title: z.string(),
  durationSeconds: z.number().nullable(),
  available: z.boolean(),
});
export type YoutubePreviewEntry = z.infer<typeof YoutubePreviewEntrySchema>;

export const YoutubePreviewSchema = z.strictObject({
  phase: z.enum(["preview"]),
  title: z.string().nullable(),
  entries: z.array(YoutubePreviewEntrySchema),
});
export type YoutubePreview = z.infer<typeof YoutubePreviewSchema>;

export const MediaFileActionSchema = z.strictObject({
  action: z.enum(["trash", "restore", "purge", "verify", "reassign", "replace"]),
  workId: z.string().uuid().nullable().optional(),
  installmentId: z.string().uuid().nullable().optional(),
  episodeId: z.string().uuid().nullable().optional(),
  expectedRevision: z.string().nullable().optional(),
  replacementFileId: z.string().uuid().nullable().optional(),
});
export type MediaFileAction = z.infer<typeof MediaFileActionSchema>;

export const UploadStartSchema = z.strictObject({
  name: z.string(),
  byteSize: z.number().int().min(0),
  idempotencyKey: z.string(),
  sha256: z.string().min(64).max(64),
});
export type UploadStart = z.infer<typeof UploadStartSchema>;

export const UploadStartedSchema = z.strictObject({
  id: z.string().uuid(),
  offset: z.number().int().min(0),
  complete: z.boolean(),
});
export type UploadStarted = z.infer<typeof UploadStartedSchema>;

export const UploadOffsetSchema = z.strictObject({
  offset: z.number().int().min(0),
});
export type UploadOffset = z.infer<typeof UploadOffsetSchema>;

export const UploadCompletedSchema = z.strictObject({
  relativePath: z.string().optional(),
  complete: z.boolean(),
  jobId: z.string().uuid().optional(),
});
export type UploadCompleted = z.infer<typeof UploadCompletedSchema>;

export const NativeUploadSchema = z.strictObject({
  id: z.string(),
  name: z.string(),
  bytes: z.number().int().min(0),
  offset: z.number().int().min(0),
  status: z.string(),
  error: z.string().nullable(),
});
export type NativeUpload = z.infer<typeof NativeUploadSchema>;

export const NativeUploadsSchema = z.array(NativeUploadSchema);
export type NativeUploads = z.infer<typeof NativeUploadsSchema>;

export const MediaCoverageSchema = z.strictObject({
  workId: z.string().uuid(),
  workTitle: z.string(),
  expectedUnits: z.number().int().min(0),
  availableUnits: z.number().int().min(0),
  missingUnits: z.number().int().min(0),
  fileCount: z.number().int().min(0),
});
export type MediaCoverage = z.infer<typeof MediaCoverageSchema>;

export const MediaCoveragePageSchema = z.strictObject({
  items: z.array(MediaCoverageSchema),
  total: z.number().int(),
  page: z.number().int(),
  pageSize: z.number().int(),
});
export type MediaCoveragePage = z.infer<typeof MediaCoveragePageSchema>;

export const DeviceMediaBatchRequestSchema = z.strictObject({
  workId: z.string().uuid(),
  fileIds: z.array(z.string().uuid()),
});
export type DeviceMediaBatchRequest = z.infer<typeof DeviceMediaBatchRequestSchema>;

export const DeviceMediaBatchResultSchema = z.array(
  z.strictObject({
    id: z.string().uuid(),
    queued: z.boolean(),
    error: z.string().nullable(),
  }),
);
export type DeviceMediaBatchResult = z.infer<typeof DeviceMediaBatchResultSchema>;

export const MediaUnitStatusSchema = z.strictObject({
  episodeId: z.string().uuid().nullable(),
  totalFiles: z.number().int().min(0),
  availableFiles: z.number().int().min(0),
  missingFiles: z.number().int().min(0),
  reviewFiles: z.number().int().min(0),
  trashedFiles: z.number().int().min(0),
  activeImports: z.number().int().min(0),
});
export type MediaUnitStatus = z.infer<typeof MediaUnitStatusSchema>;

export const MediaUnitStatusesSchema = z.array(MediaUnitStatusSchema);
export type MediaUnitStatuses = z.infer<typeof MediaUnitStatusesSchema>;

export const TorrentSourceErrorSchema = z.strictObject({
  message: z.string(),
  code: z.string().optional(),
});
export type TorrentSourceError = z.infer<typeof TorrentSourceErrorSchema>;

export const TorrentSourceChoiceSchema = z.strictObject({
  id: z.string().min(48).max(48),
  downloadKey: z.string().uuid().nullable().optional(),
  packKey: z.string().nullable().optional(),
  fileKey: z.string().nullable().optional(),
  provider: z.string(),
  reportedLanguages: z.array(z.string()).optional(),
  audioTag: z.string().nullable().optional(),
  englishInferred: z.boolean().optional(),
  resolution: z.number().int().min(0).nullable(),
  codec: z.string().nullable(),
  hdr: z.boolean(),
  sizeBytes: z.number().int().min(0).nullable(),
  seeders: z.number().int().min(0).max(4294967295).nullable(),
});
export type TorrentSourceChoice = z.infer<typeof TorrentSourceChoiceSchema>;

export const TorrentSourcesSchema = z.strictObject({
  sources: z.array(TorrentSourceChoiceSchema),
  partial: z.boolean(),
});
export type TorrentSources = z.infer<typeof TorrentSourcesSchema>;

export const TorrentSourceSelectionSchema = z.strictObject({
  installmentId: z.string().uuid(),
  episodeId: z.string().uuid().nullable().optional(),
  sourceId: z.string().min(48).max(48),
});
export type TorrentSourceSelection = z.infer<typeof TorrentSourceSelectionSchema>;

export const TorrentPlaybackLeaseSchema = z.strictObject({
  id: z.string().min(48).max(48),
  stage: z.enum(["preparing", "ready", "failed"]),
  sizeBytes: z.number().int().min(1).nullable(),
  error: z.string().nullable(),
});
export type TorrentPlaybackLease = z.infer<typeof TorrentPlaybackLeaseSchema>;

export class ApiClient {
  private readonly baseUrl: string;
  private readonly token: () => string | null;
  constructor(baseUrl: string, token: () => string | null) {
    this.baseUrl = baseUrl;
    this.token = token;
  }
  private async request(
    path: string,
    method: string,
    body?:
      | CatalogEditorCall
      | CommentMutation
      | DeviceRegistration
      | FavoriteRequest
      | LoginRequest
      | MediaFileAction
      | MediaImportRequest
      | MediaJobControl
      | PasswordUpdate
      | ProfileUpdate
      | ProviderKeyTest
      | ProviderKeyUpdate
      | RenewalRequest
      | ServerOperationRequest
      | ServerRename
      | SettingsAccountChange
      | SettingsDeviceRevocation
      | SubtitleSearch
      | TorrentAddonUpdate
      | TorrentSourceSelection
      | TrackingChange
      | UploadStart
      | WatchedRequest
      | WorkReadRequest
      | WorkReviewRequest
      | WorkSaveRequest
      | YoutubePreviewRequest,
    signal?: AbortSignal,
  ): Promise<Response> {
    const headers = new Headers();
    const token = this.token();
    if (token) headers.set("Authorization", `Bearer ${token}`);
    if (body !== undefined) headers.set("Content-Type", "application/json");
    const response = await fetch(`${this.baseUrl.replace(/\/$/, "")}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    });
    if (!response.ok) throw new globalThis.Error(`API request failed (${response.status})`);
    return response;
  }
  async getReleases(
    query: {
      season?: number;
      year?: number;
      month?: number;
      day?: number;
      kind?: "all" | "installments" | "episodes";
      scope?: "year" | "upcoming" | "undated";
      page?: number;
      pageSize?: number;
    } = {},
    signal?: AbortSignal,
  ): Promise<ReleasesPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/releases" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return ReleasesPageSchema.parse(await response.json());
  }
  async getWorkState(id: string, signal?: AbortSignal): Promise<WorkViewerState> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/state`,
      "GET",
      undefined,
      signal,
    );
    return WorkViewerStateSchema.parse(await response.json());
  }
  async setFavorite(
    id: string,
    body: FavoriteRequest,
    signal?: AbortSignal,
  ): Promise<WorkViewerState> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/favorite`,
      "PUT",
      body,
      signal,
    );
    return WorkViewerStateSchema.parse(await response.json());
  }
  async setWatched(
    id: string,
    body: WatchedRequest,
    signal?: AbortSignal,
  ): Promise<WorkViewerState> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/watched`,
      "PATCH",
      body,
      signal,
    );
    return WorkViewerStateSchema.parse(await response.json());
  }
  async getWorkActivity(
    id: string,
    query: { page?: number; includeOwnReview?: boolean } = {},
    signal?: AbortSignal,
  ): Promise<WorkActivityPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/activity` + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return WorkActivityPageSchema.parse(await response.json());
  }
  async login(body: LoginRequest, signal?: AbortSignal): Promise<LoginResponse> {
    const response = await this.request("/api/v1/auth/login", "POST", body, signal);
    return LoginResponseSchema.parse(await response.json());
  }
  async getSession(signal?: AbortSignal): Promise<Session> {
    const response = await this.request("/api/v1/auth/session", "GET", undefined, signal);
    return SessionSchema.parse(await response.json());
  }
  async logout(signal?: AbortSignal): Promise<void> {
    const response = await this.request("/api/v1/auth/logout", "POST", undefined, signal);
    if (response.status !== 204) throw new globalThis.Error("Expected an empty response");
  }
  async listWorks(
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      sort?: "title" | "year-desc" | "year-asc" | "updated-desc" | "added-desc";
      format?: "animated" | "live-action";
      audience?: "general" | "teen" | "young-adult" | "adult";
      genre?: string;
      status?: "announced" | "airing" | "completed" | "unknown";
      yearFrom?: number;
      yearTo?: number;
      includePrivate?: boolean;
      planet?: string;
    } = {},
    signal?: AbortSignal,
  ): Promise<WorkPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/works" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return WorkPageSchema.parse(await response.json());
  }
  async getWork(id: string, signal?: AbortSignal): Promise<WorkDetail> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}`,
      "GET",
      undefined,
      signal,
    );
    return WorkDetailSchema.parse(await response.json());
  }
  async getCatalogFilters(signal?: AbortSignal): Promise<CatalogFilters> {
    const response = await this.request("/api/v1/catalog/filters", "GET", undefined, signal);
    return CatalogFiltersSchema.parse(await response.json());
  }
  async getEpisodes(
    query: {
      kind?: "episodes" | "movies" | "all";
      visibility?: "public" | "private" | "all";
      watchState?: "all" | "watched" | "unwatched";
      includePrivate?: boolean;
      includeMovies?: boolean;
      q?: string;
      page?: number;
      pageSize?: number;
    } = {},
    signal?: AbortSignal,
  ): Promise<EpisodesPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/catalog/episodes" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return EpisodesPageSchema.parse(await response.json());
  }
  async listAwards(
    query: { slug?: string; year?: string; page?: number } = {},
    signal?: AbortSignal,
  ): Promise<AwardsPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/catalog/awards" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return AwardsPageSchema.parse(await response.json());
  }
  async getHomeFeed(signal?: AbortSignal): Promise<HomeFeed> {
    const response = await this.request("/api/v1/catalog/home", "GET", undefined, signal);
    return HomeFeedSchema.parse(await response.json());
  }
  async browseCatalog(
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      sort?: string;
      group?:
        | "none"
        | "year"
        | "format"
        | "audience"
        | "status"
        | "watchState"
        | "planet"
        | "genre"
        | "country"
        | "studio";
      view?: "works" | "installments";
      privacy?: "public" | "all" | "private";
      filters?: string;
      yearFrom?: number;
      yearTo?: number;
    } = {},
    signal?: AbortSignal,
  ): Promise<CatalogPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/catalog/browse" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return CatalogPageSchema.parse(await response.json());
  }
  async getCatalogFacets(
    query: {
      sort?: "added-desc";
      view?: "works" | "installments";
      privacy?: "public" | "all" | "private";
    } = {},
    signal?: AbortSignal,
  ): Promise<FacetCatalog> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/catalog/facets" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return FacetCatalogSchema.parse(await response.json());
  }
  async getRecommendations(
    query: { workId?: string } = {},
    signal?: AbortSignal,
  ): Promise<RecommendationPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/catalog/recommendations" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return RecommendationPageSchema.parse(await response.json());
  }
  async getProfile(signal?: AbortSignal): Promise<User> {
    const response = await this.request("/api/v1/me", "GET", undefined, signal);
    return UserSchema.parse(await response.json());
  }
  async updateProfile(body: ProfileUpdate, signal?: AbortSignal): Promise<User> {
    const response = await this.request("/api/v1/me", "PATCH", body, signal);
    return UserSchema.parse(await response.json());
  }
  async updatePassword(body: PasswordUpdate, signal?: AbortSignal): Promise<AccountMessage> {
    const response = await this.request("/api/v1/me/password", "POST", body, signal);
    return AccountMessageSchema.parse(await response.json());
  }
  async getAdminAccess(signal?: AbortSignal): Promise<User> {
    const response = await this.request("/api/v1/admin/access", "GET", undefined, signal);
    return UserSchema.parse(await response.json());
  }
  async getAdminWorks(
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      format?: "animated" | "live-action";
      structure?: "movie" | "series";
      workflow?: "draft" | "in_review" | "approved" | "published" | "archived";
      visibility?: "public" | "private";
      language?: "ar" | "en" | "ja";
      status?: "completed" | "ongoing" | "announced" | "unknown";
      gap?:
        | "poster"
        | "summary"
        | "arabic-name"
        | "structure"
        | "banner"
        | "logo"
        | "trailers"
        | "scores"
        | "genres"
        | "planet"
        | "credits"
        | "episode-images";
      sort?:
        | "updated"
        | "added"
        | "title"
        | "year-desc"
        | "year-asc"
        | "installments-desc"
        | "episodes-desc";
    } = {},
    signal?: AbortSignal,
  ): Promise<AdminWorksPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/works" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return AdminWorksPageSchema.parse(await response.json());
  }
  async getWorkDocument(id: string, signal?: AbortSignal): Promise<WorkDocument> {
    const response = await this.request(
      `/api/v1/admin/works/${encodeURIComponent(id)}`,
      "GET",
      undefined,
      signal,
    );
    return WorkDocumentSchema.parse(await response.json());
  }
  async readWorkDocuments(body: WorkReadRequest, signal?: AbortSignal): Promise<WorkDocuments> {
    const response = await this.request("/api/v1/admin/works/read", "POST", body, signal);
    return WorkDocumentsSchema.parse(await response.json());
  }
  async reviewWorkDocuments(body: WorkReviewRequest, signal?: AbortSignal): Promise<WorkReview> {
    const response = await this.request("/api/v1/admin/works/review", "POST", body, signal);
    return WorkReviewSchema.parse(await response.json());
  }
  async saveWorkDocuments(body: WorkSaveRequest, signal?: AbortSignal): Promise<WorkSaved> {
    const response = await this.request("/api/v1/admin/works/save", "POST", body, signal);
    return WorkSavedSchema.parse(await response.json());
  }
  async callCatalogEditor(
    body: CatalogEditorCall,
    signal?: AbortSignal,
  ): Promise<CatalogEditorReply> {
    const response = await this.request("/api/v1/admin/editor", "POST", body, signal);
    return CatalogEditorReplySchema.parse(await response.json());
  }
  async getServerInfo(signal?: AbortSignal): Promise<ServerInfo> {
    const response = await this.request("/api/v1/server/info", "GET", undefined, signal);
    return ServerInfoSchema.parse(await response.json());
  }
  async syncWorkTracking(
    id: string,
    body: TrackingChange,
    signal?: AbortSignal,
  ): Promise<WorkViewerState> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/tracking`,
      "PATCH",
      body,
      signal,
    );
    return WorkViewerStateSchema.parse(await response.json());
  }
  async getAdminWorkSelection(
    query: {
      q?: string;
      format?: "animated" | "live-action";
      structure?: "movie" | "series";
      workflow?: "draft" | "in_review" | "approved" | "published" | "archived";
      visibility?: "public" | "private";
      language?: "ar" | "en" | "ja";
      status?: "completed" | "ongoing" | "announced" | "unknown";
      gap?:
        | "poster"
        | "summary"
        | "arabic-name"
        | "structure"
        | "banner"
        | "logo"
        | "trailers"
        | "scores"
        | "genres"
        | "planet"
        | "credits"
        | "episode-images";
      sort?:
        | "updated"
        | "added"
        | "title"
        | "year-desc"
        | "year-asc"
        | "installments-desc"
        | "episodes-desc";
    } = {},
    signal?: AbortSignal,
  ): Promise<AdminWorkSelection> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/works/selection" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return AdminWorkSelectionSchema.parse(await response.json());
  }
  async getAdminDatabaseSchema(signal?: AbortSignal): Promise<DatabaseSchema> {
    const response = await this.request("/api/v1/admin/database/schema", "GET", undefined, signal);
    return DatabaseSchemaSchema.parse(await response.json());
  }
  async getAdminDatabaseTable(
    table: string,
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      filterColumn?: string;
      filterValue?: string;
      sortColumn?: string;
      sortDescending?: boolean;
    } = {},
    signal?: AbortSignal,
  ): Promise<DatabasePage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      `/api/v1/admin/database/${encodeURIComponent(table)}` + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return DatabasePageSchema.parse(await response.json());
  }
  async registerDevice(body: DeviceRegistration, signal?: AbortSignal): Promise<DeviceRegistered> {
    const response = await this.request("/api/v1/me/device", "POST", body, signal);
    return DeviceRegisteredSchema.parse(await response.json());
  }
  async changeWorkComment(
    id: string,
    body: CommentMutation,
    signal?: AbortSignal,
  ): Promise<CommentChanged> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/comments`,
      "POST",
      body,
      signal,
    );
    return CommentChangedSchema.parse(await response.json());
  }
  async getPublicProfile(id: string, signal?: AbortSignal): Promise<PublicProfile> {
    const response = await this.request(
      `/api/v1/profiles/${encodeURIComponent(id)}`,
      "GET",
      undefined,
      signal,
    );
    return PublicProfileSchema.parse(await response.json());
  }
  async getProfileOverview(id: string, signal?: AbortSignal): Promise<ProfileOverview> {
    const response = await this.request(
      `/api/v1/profiles/${encodeURIComponent(id)}/overview`,
      "GET",
      undefined,
      signal,
    );
    return ProfileOverviewSchema.parse(await response.json());
  }
  async getProfileEntries(
    id: string,
    query: { section: ProfileSection; page?: number },
    signal?: AbortSignal,
  ): Promise<ProfileEntries> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      `/api/v1/profiles/${encodeURIComponent(id)}/entries` + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return ProfileEntriesSchema.parse(await response.json());
  }
  async getSubtitleProviderStatus(signal?: AbortSignal): Promise<SubtitleProviderStatus> {
    const response = await this.request("/api/v1/subtitles/status", "GET", undefined, signal);
    return SubtitleProviderStatusSchema.parse(await response.json());
  }
  async searchSubtitles(
    body: SubtitleSearch,
    signal?: AbortSignal,
  ): Promise<SubtitleSearchResults> {
    const response = await this.request("/api/v1/subtitles/search", "POST", body, signal);
    return SubtitleSearchResultsSchema.parse(await response.json());
  }
  async getServerOverview(signal?: AbortSignal): Promise<ServerOverview> {
    const response = await this.request("/api/v1/admin/server/overview", "GET", undefined, signal);
    return ServerOverviewSchema.parse(await response.json());
  }
  async getServerSettings(signal?: AbortSignal): Promise<ServerSettings> {
    const response = await this.request("/api/v1/admin/server/settings", "GET", undefined, signal);
    return ServerSettingsSchema.parse(await response.json());
  }
  async renameServer(body: ServerRename, signal?: AbortSignal): Promise<ServerIdentity> {
    const response = await this.request("/api/v1/admin/server/settings", "PATCH", body, signal);
    return ServerIdentitySchema.parse(await response.json());
  }
  async getSettingsAccounts(
    query: { page?: number; q?: string } = {},
    signal?: AbortSignal,
  ): Promise<SettingsAccounts> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/settings/accounts" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return SettingsAccountsSchema.parse(await response.json());
  }
  async changeSettingsAccount(
    id: string,
    body: SettingsAccountChange,
    signal?: AbortSignal,
  ): Promise<SettingsAccessChanged> {
    const response = await this.request(
      `/api/v1/admin/settings/accounts/${encodeURIComponent(id)}`,
      "PATCH",
      body,
      signal,
    );
    return SettingsAccessChangedSchema.parse(await response.json());
  }
  async getSettingsDevices(
    query: { page?: number; q?: string } = {},
    signal?: AbortSignal,
  ): Promise<SettingsDevices> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/settings/devices" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return SettingsDevicesSchema.parse(await response.json());
  }
  async revokeSettingsDevice(
    id: string,
    body: SettingsDeviceRevocation,
    signal?: AbortSignal,
  ): Promise<SettingsAccessChanged> {
    const response = await this.request(
      `/api/v1/admin/settings/devices/${encodeURIComponent(id)}`,
      "PATCH",
      body,
      signal,
    );
    return SettingsAccessChangedSchema.parse(await response.json());
  }
  async updateProviderKey(
    body: ProviderKeyUpdate,
    signal?: AbortSignal,
  ): Promise<ProviderSettings> {
    const response = await this.request("/api/v1/admin/server/providers", "PUT", body, signal);
    return ProviderSettingsSchema.parse(await response.json());
  }
  async testProviderKey(
    body: ProviderKeyTest,
    signal?: AbortSignal,
  ): Promise<ProviderKeyTestResult> {
    const response = await this.request(
      "/api/v1/admin/server/providers/test",
      "POST",
      body,
      signal,
    );
    return ProviderKeyTestResultSchema.parse(await response.json());
  }
  async getTorrentAddonSettings(signal?: AbortSignal): Promise<TorrentAddonSettings> {
    const response = await this.request(
      "/api/v1/admin/server/torrent-addons",
      "GET",
      undefined,
      signal,
    );
    return TorrentAddonSettingsSchema.parse(await response.json());
  }
  async saveTorrentAddons(
    body: TorrentAddonUpdate,
    signal?: AbortSignal,
  ): Promise<TorrentAddonSaveResult> {
    const response = await this.request("/api/v1/admin/server/torrent-addons", "PUT", body, signal);
    return TorrentAddonSaveResultSchema.parse(await response.json());
  }
  async previewTorrentAddons(
    body: TorrentAddonUpdate,
    signal?: AbortSignal,
  ): Promise<TorrentAddonPreview> {
    const response = await this.request(
      "/api/v1/admin/server/torrent-addons/preview",
      "POST",
      body,
      signal,
    );
    return TorrentAddonPreviewSchema.parse(await response.json());
  }
  async searchSubdl(body: SubtitleSearch, signal?: AbortSignal): Promise<SubdlResults> {
    const response = await this.request("/api/v1/subtitles/subdl/search", "POST", body, signal);
    return SubdlResultsSchema.parse(await response.json());
  }
  async getTrailers(
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      format?: "animated" | "live-action";
      media?: "music" | "trailer";
      sort?: "newest" | "title";
    } = {},
    signal?: AbortSignal,
  ): Promise<TrailersPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/catalog/trailers" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return TrailersPageSchema.parse(await response.json());
  }
  async getServerOperations(signal?: AbortSignal): Promise<ServerOperations> {
    const response = await this.request(
      "/api/v1/admin/server/operations",
      "GET",
      undefined,
      signal,
    );
    return ServerOperationsSchema.parse(await response.json());
  }
  async requestServerOperation(
    body: ServerOperationRequest,
    signal?: AbortSignal,
  ): Promise<ServerOperationQueued> {
    const response = await this.request("/api/v1/admin/server/operations", "POST", body, signal);
    return ServerOperationQueuedSchema.parse(await response.json());
  }
  async renewSession(body: RenewalRequest, signal?: AbortSignal): Promise<LoginResponse> {
    const response = await this.request("/api/v1/auth/renew", "POST", body, signal);
    return LoginResponseSchema.parse(await response.json());
  }
  async getWorkMedia(id: string, signal?: AbortSignal): Promise<ServerMediaFiles> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/media`,
      "GET",
      undefined,
      signal,
    );
    return ServerMediaFilesSchema.parse(await response.json());
  }
  async getServerMedia(
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      workId?: string;
      mediaState?: "all" | "present" | "needs-review" | "trash" | "missing";
      mediaSource?: "all" | "server-folder" | "upload" | "youtube";
      installmentId?: string;
      episodeIds?: string;
    } = {},
    signal?: AbortSignal,
  ): Promise<ServerMediaPage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/media" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return ServerMediaPageSchema.parse(await response.json());
  }
  async getMediaIncoming(
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      workId?: string;
      sourceRoot?: "incoming" | "library";
    } = {},
    signal?: AbortSignal,
  ): Promise<MediaIncoming> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/media/incoming" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return MediaIncomingSchema.parse(await response.json());
  }
  async getMediaJobs(
    query: { page?: number; pageSize?: number; q?: string; workId?: string } = {},
    signal?: AbortSignal,
  ): Promise<MediaJobs> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/media/jobs" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return MediaJobsSchema.parse(await response.json());
  }
  async queueMediaImport(body: MediaImportRequest, signal?: AbortSignal): Promise<MediaQueued> {
    const response = await this.request("/api/v1/admin/media/jobs", "POST", body, signal);
    return MediaQueuedSchema.parse(await response.json());
  }
  async controlMediaJob(
    id: string,
    body: MediaJobControl,
    signal?: AbortSignal,
  ): Promise<MediaActionResult> {
    const response = await this.request(
      `/api/v1/admin/media/jobs/${encodeURIComponent(id)}`,
      "POST",
      body,
      signal,
    );
    return MediaActionResultSchema.parse(await response.json());
  }
  async getMediaContent(id: string, signal?: AbortSignal): Promise<Response> {
    const response = await this.request(
      `/api/v1/media/${encodeURIComponent(id)}/content`,
      "GET",
      undefined,
      signal,
    );
    return response;
  }
  async previewYoutubeMedia(
    body: YoutubePreviewRequest,
    signal?: AbortSignal,
  ): Promise<MediaQueued> {
    const response = await this.request("/api/v1/admin/media/youtube", "POST", body, signal);
    return MediaQueuedSchema.parse(await response.json());
  }
  async manageMediaFile(
    id: string,
    body: MediaFileAction,
    signal?: AbortSignal,
  ): Promise<MediaQueued> {
    const response = await this.request(
      `/api/v1/admin/media/${encodeURIComponent(id)}`,
      "POST",
      body,
      signal,
    );
    return MediaQueuedSchema.parse(await response.json());
  }
  async startMediaUpload(body: UploadStart, signal?: AbortSignal): Promise<UploadStarted> {
    const response = await this.request("/api/v1/admin/media/uploads", "POST", body, signal);
    return UploadStartedSchema.parse(await response.json());
  }
  async completeMediaUpload(id: string, signal?: AbortSignal): Promise<UploadCompleted> {
    const response = await this.request(
      `/api/v1/admin/media/uploads/${encodeURIComponent(id)}/complete`,
      "POST",
      undefined,
      signal,
    );
    return UploadCompletedSchema.parse(await response.json());
  }
  async getMediaCoverage(
    query: {
      page?: number;
      pageSize?: number;
      q?: string;
      workId?: string;
      mediaState?: "all" | "present" | "needs-review" | "trash" | "missing";
    } = {},
    signal?: AbortSignal,
  ): Promise<MediaCoveragePage> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/media/coverage" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return MediaCoveragePageSchema.parse(await response.json());
  }
  async getMediaSubtitle(id: string, index: number, signal?: AbortSignal): Promise<Response> {
    const response = await this.request(
      `/api/v1/media/{id}/subtitles/${encodeURIComponent(index)}`,
      "GET",
      undefined,
      signal,
    );
    return response;
  }
  async getMediaUnits(
    query: { workId: string; installmentId: string; episodeIds: string },
    signal?: AbortSignal,
  ): Promise<MediaUnitStatuses> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      "/api/v1/admin/media/units" + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return MediaUnitStatusesSchema.parse(await response.json());
  }
  async listTorrentSources(
    id: string,
    query: { installmentId: string; episodeId?: string },
    signal?: AbortSignal,
  ): Promise<TorrentSources> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query))
      if (value !== undefined) params.set(key, String(value));
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/torrent-sources` + (params.size ? `?${params}` : ""),
      "GET",
      undefined,
      signal,
    );
    return TorrentSourcesSchema.parse(await response.json());
  }
  async selectTorrentSource(
    id: string,
    body: TorrentSourceSelection,
    signal?: AbortSignal,
  ): Promise<void> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(id)}/torrent-sources`,
      "POST",
      body,
      signal,
    );
    if (response.status !== 204) throw new globalThis.Error("Expected an empty response");
  }
  async startTorrentPlayback(
    work: string,
    body: TorrentSourceSelection,
    signal?: AbortSignal,
  ): Promise<TorrentPlaybackLease> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(work)}/torrent-playback`,
      "POST",
      body,
      signal,
    );
    return TorrentPlaybackLeaseSchema.parse(await response.json());
  }
  async startTorrentDownload(
    work: string,
    body: TorrentSourceSelection,
    signal?: AbortSignal,
  ): Promise<TorrentPlaybackLease> {
    const response = await this.request(
      `/api/v1/works/${encodeURIComponent(work)}/torrent-download`,
      "POST",
      body,
      signal,
    );
    return TorrentPlaybackLeaseSchema.parse(await response.json());
  }
  async getTorrentPlayback(id: string, signal?: AbortSignal): Promise<TorrentPlaybackLease> {
    const response = await this.request(
      `/api/v1/torrent-playback/${encodeURIComponent(id)}`,
      "GET",
      undefined,
      signal,
    );
    return TorrentPlaybackLeaseSchema.parse(await response.json());
  }
  async renewTorrentPlayback(id: string, signal?: AbortSignal): Promise<TorrentPlaybackLease> {
    const response = await this.request(
      `/api/v1/torrent-playback/${encodeURIComponent(id)}`,
      "PUT",
      undefined,
      signal,
    );
    return TorrentPlaybackLeaseSchema.parse(await response.json());
  }
  async closeTorrentPlayback(id: string, signal?: AbortSignal): Promise<void> {
    const response = await this.request(
      `/api/v1/torrent-playback/${encodeURIComponent(id)}`,
      "DELETE",
      undefined,
      signal,
    );
    if (response.status !== 204) throw new globalThis.Error("Expected an empty response");
  }
}
