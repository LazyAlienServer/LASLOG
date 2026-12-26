// The contract job supplies this module in a temporary directory. No Nuxt build required.
import type { paths } from 'laslog-openapi';
import type { BulletinItem, fetchBulletins, readAnnouncementConfirmation } from '../../front-end/app/utils/bulletins';
import type { fetchAdminAssignments, fetchAdminInvitations, fetchAdminRedemptions } from '../../front-end/app/utils/admin-history';
import type { fetchLikers, setLike } from '../../front-end/app/utils/content-likes';
import type { fetchEntry, redeemInvitation } from '../../front-end/app/utils/entry';
import type { searchPreview } from '../../front-end/app/utils/global-search';
import type { fetchOwnProfile, initializeOwnProfile } from '../../front-end/app/utils/profile';
import type { fetchGovernancePeople, fetchManagedPerson, fetchPeoplePage, fetchProfilePresentation } from '../../front-end/app/utils/people';
import type { fetchMemberConnections, fetchMemberGames, fetchMemberProjects, fetchMemberWorks } from '../../front-end/app/utils/managed-members';
import type { fetchNotificationContext } from '../../front-end/app/utils/notifications';
import type { fetchPersonSummary, fetchPersonProjects } from '../../front-end/app/utils/person-overview';
import type { fetchProjectActivity, fetchProjectPost } from '../../front-end/app/utils/project-activity';
import type { fetchDocumentBudget, fetchProjectMedia } from '../../front-end/app/utils/project-media';
import type { changeProjectState, fetchProjectClassification, fetchProjectProfile } from '../../front-end/app/utils/project-profile';
import type { fetchProjects, fetchProjectAuthority } from '../../front-end/app/utils/projects';
import type { fetchProjectTaskGraph } from '../../front-end/app/utils/project-task-graph';
import type { editServerPresentation, fetchServer, fetchServerPresentation } from '../../front-end/app/utils/servers';
import type { storageDetail, storageResources, storageSummary } from '../../front-end/app/utils/storage-admin';

type Data<Operation extends { responses: { 200: { content: { 'application/json': { data: unknown } } } } }> =
  Operation['responses'][200]['content']['application/json']['data'];
type Client<F extends (...args: never[]) => unknown> = Awaited<ReturnType<F>>;

// Server responses must fit the corresponding client projection. For inputs the direction reverses.
type Fits<Expected, Actual extends Expected> = Actual;
type Matches<Expected, Actual> = [Expected, Actual] extends [Actual, Expected] ? true : false;
type Entry = Client<typeof fetchEntry>;
// The decoder additionally checks the state/missing correlation; OpenAPI describes an array, not tuples.
type EntryShape = Omit<Entry, 'initialization'> & {
  initialization: { state: Entry['initialization']['state']; missing: Entry['initialization']['missing'][number][] };
};
type Redeem = paths['/api/v1/invitations/redeem']['post'];
type Command = Redeem['requestBody']['content']['application/json'];
type CommunityPeople = Data<paths['/api/v1/people']['get']>;
type Unranked<T> = Exclude<T, { items: { rank: number }[] }>;
// The search decoder drops nullable preview fields and checks required fields by section.
type SearchPreview = Client<typeof searchPreview>;
type SearchBlock = NonNullable<SearchPreview[keyof SearchPreview]>;
type SearchHit = SearchBlock['items'][number];
type SearchPreviewWire = Partial<Record<keyof SearchPreview, Omit<SearchBlock, 'items'> & {
  items: { [K in keyof SearchHit]: SearchHit[K] | (undefined extends SearchHit[K] ? null : never) }[];
}>>;
type ServerPresentation = paths['/api/v1/servers/{id}/presentation'];
type SavePresentation = ServerPresentation['put']['requestBody']['content']['application/json'];
type Timeline = Data<paths['/api/v1/projects/{project}/activity']['get']>;
type Activity = Client<typeof fetchProjectActivity>;
type ActivityKey = Pick<Activity['items'][number], 'id' | 'type' | 'occurredAt'>;
type PostDetail = paths['/api/v1/projects/{project}/posts/{post}']['get'];
type PostResponse = PostDetail['responses'][200];
type VersionedPost = Exclude<PostResponse['content']['application/json'], { requestId: unknown }>;
type Post = Client<typeof fetchProjectPost>;
type PostRow = VersionedPost['data'];
// The detail schema reuses the timeline row. Only the POST branch guarantees these fields;
// author and editedAt can still be null. The decoder checks both token formats at runtime.
type PostProjection = {
  [K in keyof Post]: K extends 'type' ? Extract<PostRow[K], 'POST'>
    : K extends 'body' | 'etag' | 'likes' ? NonNullable<PostRow[K]> : PostRow[K];
};
type StorageList = paths['/api/v1/admin/storage/resources']['get'];
type StorageDetail = paths['/api/v1/admin/storage/resources/{kind}/{id}']['get'];
type StorageFilters = Parameters<typeof storageResources>[0];
type BulletinProjection<Fields extends keyof BulletinItem> =
  Omit<Client<typeof fetchBulletins>, 'items'> & { items: Pick<BulletinItem, Fields>[] };
type CommonBulletinFields = 'id' | 'scopeKind' | 'scopeId' | 'scopeName' | 'title' | 'state' | 'updatedAt';
type AnnouncementPage = BulletinProjection<CommonBulletinFields | 'pinPosition' | 'priority' | 'confirmation'>;
type PollPage = BulletinProjection<CommonBulletinFields | 'archived'>;

export type BrowserContract = [
  Fits<EntryShape, Data<paths['/api/v1/entry-state']['get']>>,
  Fits<Client<typeof redeemInvitation>, Data<Redeem>>,
  Fits<Command, { token: Parameters<typeof redeemInvitation>[0]; confirmed: true }>,
  Fits<NonNullable<Command['serverConsents']>, Parameters<typeof redeemInvitation>[2]>,
  Fits<Client<typeof fetchOwnProfile>, Data<paths['/api/v1/me/profile']['get']>>,
  Fits<Client<typeof initializeOwnProfile>, Data<paths['/api/v1/me/profile/initialization']['put']>>,
  Fits<Client<typeof fetchPeoplePage>, Unranked<Extract<CommunityPeople, { total: number }>>>,
  Fits<SearchPreviewWire, Data<paths['/api/v1/overview/search']['post']>['sections']>,
  Fits<Client<typeof fetchGovernancePeople>, Data<paths['/api/v1/admin/people']['get']>>,
  Fits<Client<typeof fetchProfilePresentation>, Data<paths['/api/v1/profiles/{selector}']['get']>>,
  Fits<Client<typeof fetchPersonSummary>, Data<paths['/api/v1/profiles/{person}/community-summary']['get']>>,
  Fits<Client<typeof fetchPersonProjects>, Data<paths['/api/v1/profiles/{person}/projects']['get']>>,
  Fits<Client<typeof fetchAdminInvitations>, Data<paths['/api/v1/admin/invitations']['get']>>,
  Fits<Client<typeof fetchAdminRedemptions>, Data<paths['/api/v1/admin/invitations/{id}/redemptions']['get']>>,
  Fits<Client<typeof fetchAdminAssignments>, Data<paths['/api/v1/admin/visitor-assignments']['get']>>,
  Fits<{ person: Omit<Client<typeof fetchManagedPerson>, 'platformAppointment'>; platformAppointment: boolean }, Data<paths['/api/v1/admin/people/{selector}']['get']>>,
  Fits<Client<typeof fetchMemberGames>, Data<paths['/api/v1/admin/people/{selector}/games']['get']>>,
  Fits<Client<typeof fetchMemberConnections>, Data<paths['/api/v1/admin/people/{selector}/connections']['get']>>,
  Fits<Client<typeof fetchMemberProjects>, Data<paths['/api/v1/admin/people/{selector}/projects']['get']>>,
  Fits<Client<typeof fetchMemberWorks>, Data<paths['/api/v1/admin/people/{selector}/works']['get']>>,
  Fits<Client<typeof fetchProjects>, Unranked<Data<paths['/api/v1/projects']['get']>>>,
  Fits<Client<typeof fetchProjectProfile>, Data<paths['/api/v1/projects/{project}']['get']>>,
  Fits<Client<typeof fetchProjectAuthority>, Data<paths['/api/v1/projects/{project}/authority']['get']>>,
  Fits<Client<typeof fetchProjectTaskGraph>, Data<paths['/api/v1/projects/{project}/tasks/graph']['get']>>,
  Fits<Client<typeof fetchProjectClassification>, Data<paths['/api/v1/projects/{project}/classification']['get']>>,
  Fits<Client<typeof changeProjectState>, Data<paths['/api/v1/projects/{project}/classification']['post']>>,
  Fits<Client<typeof changeProjectState>, Data<paths['/api/v1/projects/{project}/business-status']['post']>>,
  Fits<Client<typeof fetchServerPresentation>, Data<ServerPresentation['get']>>,
  Fits<Client<typeof fetchServer>, ServerPresentation['put']['responses'][200]['content']['application/json']>,
  Fits<SavePresentation, Parameters<typeof editServerPresentation>[1] & { confirmed: true }>,
  Fits<AnnouncementPage, Unranked<Data<paths['/api/v1/announcements/browse']['get']>>>,
  Fits<AnnouncementPage, Data<paths['/api/v1/announcements/manageable']['get']>>,
  Fits<PollPage, Data<paths['/api/v1/polls/browse']['get']>>,
  Fits<PollPage, Data<paths['/api/v1/polls/manageable']['get']>>,
  Fits<Client<typeof readAnnouncementConfirmation>, Data<paths['/api/v1/announcements/{id}/acknowledgements/summary']['get']>>,
  // The activity decoder also checks each row type and that the pinned entry is a post.
  Fits<Omit<Activity, 'items' | 'pinned'> & { items: ActivityKey[]; pinned: ActivityKey | null }, Timeline>,
  Fits<true, Matches<'versioned' | undefined, NonNullable<PostDetail['parameters']['query']>['representation']>>,
  Fits<true, Matches<'data', keyof VersionedPost>>,
  Fits<{ ETag?: string }, Pick<PostResponse['headers'], 'ETag'>>,
  Fits<true, Matches<Post, PostProjection>>,
  // Generated types preserve nullable fields, but not ready/volume or PROJECT/projectId constraints.
  Fits<true, Matches<Client<typeof storageSummary>, Data<paths['/api/v1/admin/storage/summary']['get']>>>,
  Fits<true, Matches<Client<typeof storageResources>, Data<StorageList>>>,
  Fits<true, Matches<Client<typeof storageDetail>, Data<StorageDetail>>>,
  Fits<true, Matches<Exclude<StorageFilters['kind'], ''> | undefined, NonNullable<StorageList['parameters']['query']>['kind']>>,
  Fits<true, Matches<Parameters<typeof storageDetail>[0], StorageDetail['parameters']['path']['kind']>>,
  Fits<Client<typeof fetchNotificationContext>, Data<paths['/api/v1/me/notifications/{id}/context']['get']>>,
  Fits<Client<typeof fetchProjectMedia>, Data<paths['/api/v1/projects/{project}/media']['get']>>,
  Fits<Client<typeof fetchDocumentBudget>, Data<paths['/api/v1/projects/{project}/media/{kind}/{document}/uploads']['get']>>,
  Fits<Client<typeof setLike>, Data<paths['/api/v1/projects/{project}/posts/{post}/like']['put']>>,
  Fits<Client<typeof setLike>, Data<paths['/api/v1/works/{work}/like']['put']>>,
  Fits<Client<typeof fetchLikers>, Data<paths['/api/v1/projects/{project}/posts/{post}/likes']['get']>>,
  Fits<Client<typeof fetchLikers>, Data<paths['/api/v1/works/{work}/likes']['get']>>,
];
