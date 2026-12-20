---
title: "Foire aux questions | Pillsner"
description: "Réponses aux questions les plus fréquentes sur Pillsner : s'agit-il d'un dispositif médical, fonctionne-t-il hors ligne, que se passe-t-il sur un nouveau téléphone, et comment vos données restent-elles privées."
slug: "faq"
type: "faq"
params:
  hero:
    eyebrow: "FAQ"
    heading: "Foire aux questions"
    lead: "Les questions les plus fréquentes, répondues simplement. Si la vôtre n'y figure pas, dites-le-nous — les liens en bas de chaque page mènent à un vrai suivi des demandes."
  questions:
    - question: "Pillsner est-elle un dispositif médical ?"
      answer:
        - "Non. Pillsner est un rappel et un relevé, pas un dispositif médical et pas une source de conseils médicaux. Elle ne vérifie ni les doses, ni les interactions, ni rien d'autre qu'un pharmacien ou un médecin vérifierait."
        - "Ne vous y fiez jamais non plus comme unique rappel : un téléphone peut être éteint, silencieux ou déchargé. Pillsner le précise dans l'avertissement qu'elle affiche avant que vous n'ajoutiez votre premier médicament."
    - question: "Pillsner fonctionne-t-elle hors ligne ?"
      answer:
        - "Toujours. Pillsner ne déclare aucune permission internet, elle fonctionne donc exactement de la même façon en mode avion qu'à la maison. Rien de ce qu'elle fait n'a besoin d'une connexion."
    - question: "Est-ce payant, et y a-t-il des publicités ?"
      answer:
        - "Pillsner est gratuite, sans publicité, sans abonnement et sans achat intégré. Elle est open source, et le code est sur GitHub pour que chacun puisse le lire."
    - question: "Ai-je besoin d'un compte ?"
      answer:
        - "Non. Il n'y a ni inscription, ni profil, ni mot de passe. Vous installez l'application et commencez à ajouter des médicaments."
    - question: "Le rappel arrivera-t-il si mon téléphone est en veille ?"
      answer:
        - "Oui. Pillsner programme ses rappels comme de véritables alarmes exactes, qu'Android délivre même quand le téléphone est en veille prolongée. C'est aussi pourquoi un médicament programmé place une icône d'alarme dans votre barre d'état."
        - "Si une prise arrive un jour à échéance et qu'aucun rappel n'est apparu, l'écran d'accueil vous le signale et vous oriente vers les réglages d'arrière-plan qui en sont la cause."
    - question: "Que se passe-t-il quand je change de téléphone ?"
      answer:
        - "Emportez vos données avec vous. Sur l'ancien téléphone, ouvrez les Réglages et touchez Exporter les données : Pillsner enregistre vos médicaments, horaires, stock et historique dans un seul fichier, verrouillé par une phrase secrète que vous choisissez. Placez ce fichier à un endroit accessible depuis le nouveau téléphone, puis touchez Importer les données sur celui-ci et saisissez la même phrase secrète."
        - "L'importation remplace tout ce qui se trouve sur le nouveau téléphone par le contenu du fichier, après votre confirmation. Une phrase secrète oubliée ne peut pas être récupérée : conservez-la précieusement. Votre langue, votre thème et le verrouillage de l'application ne figurent pas dans le fichier ; vous les configurez de nouveau sur le nouveau téléphone."
        - "Si la sauvegarde d'Android est activée pour votre compte Google, Android peut aussi restaurer de lui-même les données de Pillsner sur votre nouveau téléphone. Le verrouillage de l'application est exclu de cette sauvegarde également."
    - question: "Puis-je supprimer un médicament ?"
      answer:
        - "Un médicament n'est jamais supprimé ; en arrêter un le désactive. Le médicament, ses horaires et chaque prise qu'il a produite restent sur votre appareil, pour que votre historique garde du sens."
        - "Si vous voulez tout effacer, les Réglages proposent un bouton Réinitialiser l'application qui supprime définitivement chaque médicament, horaire et prise."
    - question: "Quelle est la différence entre une prise passée et une prise manquée ?"
      answer:
        - "Une prise passée est une prise à laquelle vous avez délibérément répondu par Je ne vais pas le prendre. Une prise manquée est une prise à laquelle vous n'avez jamais répondu, et qui devient manquée lorsque la prise suivante est due ou 24 heures plus tard, selon ce qui arrive en premier."
    - question: "J'ai donné la mauvaise réponse pour une prise. Puis-je la modifier ?"
      answer:
        - "Oui, pour les prises des 14 derniers jours. Ouvrez le médicament, choisissez Historique d'utilisation dans son menu et touchez la prise sous Doses récentes. Choisissez Je l'ai pris ou Je ne l'ai pas pris, puis touchez Enregistrer."
        - "Je l'ai pris enregistre la prise comme effectuée à son heure prévue ; Je ne l'ai pas pris l'enregistre comme passée. Si vous suivez votre stock, Pillsner remet ou retire les comprimés en conséquence. La prise est marquée comme corrigée, pour que l'historique reste honnête."
    - question: "Pillsner suit-elle le stock ou me rappelle-t-elle de renouveler une ordonnance ?"
      answer:
        - "Elle suit le stock, si vous le souhaitez. Ajoutez du stock à un médicament et Pillsner déduit chaque prise, en commençant par le lot qui expire le premier. Quand ce qu'il reste ne suffira pas pour la semaine à venir, elle vous prévient, pour que vous puissiez faire renouveler votre ordonnance à temps."
        - "Elle ne commande jamais rien et ne contacte pas votre pharmacie : Pillsner n'a aucun accès à Internet. L'avertissement est un rappel ; la commande reste entre vos mains."
    - question: "Ma dose est inférieure à un comprimé. Comment Pillsner la compte-t-elle ?"
      answer:
        - "Comme un comprimé entier. Un comprimé entamé ne peut pas retourner dans l'emballage, donc toute partie d'une pilule utilisée compte comme la pilule entière. Une dose de 40 mg prise sur des comprimés de 500 mg retire un comprimé de votre stock."
        - "Si vous avez aussi des comprimés dont le dosage correspond à la dose, Pillsner prend la dose sur ceux-là, pour qu'aucun comprimé ne soit gaspillé. Si vous coupez vos comprimés volontairement et prenez l'autre moitié plus tard, chaque prise compte quand même un comprimé entier : Pillsner vous prévient alors un peu tôt plutôt que trop tard."
    - question: "Pillsner peut-elle lire l'étiquette de mon médicament ?"
      answer:
        - "Oui, lorsque vous ajoutez un médicament. Touchez Scanner une étiquette, puis dirigez l'appareil photo vers l'étiquette de la pharmacie ou la boîte, ou choisissez une photo déjà prise. Pillsner remplit le nom, la dose, la fréquence de prise et les dates qu'elle parvient à lire."
        - "Vérifiez chaque champ avant d'enregistrer : un scan est un point de départ, pas une réponse définitive. Le texte est lu sur votre téléphone, sans connexion, et ni l'image ni le texte ne sont conservés."
    - question: "Y a-t-il un mode sombre ?"
      answer:
        - "Oui. Par défaut, Pillsner suit le réglage clair ou sombre de votre téléphone. Sous Thème, dans les Réglages, vous pouvez choisir Clair ou Sombre à la place. L'application montre garde sa propre apparence."
    - question: "Quelles langues Pillsner parle-t-elle ?"
      answer:
        - "L'anglais, le néerlandais, l'allemand, le français, l'espagnol et le portugais. L'application suit d'elle-même la langue de votre téléphone, et vous pouvez la remplacer dans les Réglages."
    - question: "Ai-je besoin d'une montre Wear OS ?"
      answer:
        - "Non. L'application montre est facultative. Sans montre, tout fonctionne depuis le téléphone ; avec une montre, vous voyez aussi à votre poignet les prises à venir dans les six prochaines heures."
    - question: "Combien de temps Pillsner conserve-t-elle mon historique ?"
      answer:
        - "Une année glissante. Les prises de plus d'un an sont supprimées automatiquement ; vos médicaments et leurs horaires ne sont jamais touchés par cela."
  cta:
    heading: "Toujours bloqué ?"
    body: "Dites-nous ce qui n'a pas fonctionné, ou ce que vous aimeriez que Pillsner fasse."
---
